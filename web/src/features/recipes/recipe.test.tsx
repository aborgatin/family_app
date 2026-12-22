import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, sessionHandler } from '@/test/fixtures';
import { backLink } from '@/test/navBar';
import { ingredient, recipeRow, recipeRows, step } from '@/test/recipes';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { layOutRows } from '@/test/sortable';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';

// A Recipe's own screen `/recipes/:id` and its form `/recipes/:id/edit` (spec #218, ticket #252):
// what it shows, «В избранные», the servings stepper, filling it in, and deleting it.

beforeEach(() => {
  localStorage.clear();
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  layOutRows();
});

const onion = ingredient('Лук', { amount: 2, unit: 'шт', remark: 'мелко нарезать' });
const beef = ingredient('Говядина', { amount: 500, unit: 'г' });
const salt = ingredient('Соль', { remark: 'по вкусу' });
const boil = step('Сварить бульон.\nСнять пену.');
const serve = step('Подать.');

/** A Recipe with every field. */
function borsch(fields: Record<string, unknown> = {}) {
  return recipeRow('Борщ', {
    minutes: 90,
    servings: 4,
    ingredients: [onion, beef, salt],
    steps: [boil, serve],
    source: 'https://example.com/borsch?a=1',
    note: 'Бабушкин',
    makeAhead: true,
    kcal: 320,
    protein: 18,
    ...fields,
  });
}

function open(recipe: { id: string }, screenPath = '') {
  syncServer.seed('recipe', [recipe]);
  return renderApp(`/recipes/${recipe.id}${screenPath}`);
}

/** The server's copy of the Recipe, once `fields` have reached it. */
async function saved(id: string, fields: Record<string, unknown>) {
  await waitFor(() => {
    expect(syncServer.row('recipe', id)).toMatchObject(fields);
  });
}

describe('A Recipe', () => {
  it('shows everything it has', async () => {
    open(borsch());

    expect(await screen.findByRole('heading', { level: 1, name: 'Борщ' })).toBeInTheDocument();
    expect(screen.getByText('90 мин · Заготовка')).toBeInTheDocument();
    const ingredients = screen.getByRole('region', { name: 'Ингредиенты' });
    expect(ingredients).toHaveTextContent('Лукмелко нарезать2 шт');
    expect(ingredients).toHaveTextContent('Говядина500 г');
    expect(ingredients).toHaveTextContent('Сольпо вкусу');
    const steps = screen.getByRole('region', { name: 'Приготовление' });
    expect(steps).toHaveTextContent('1Сварить бульон. Снять пену.2Подать.');
    const link = screen.getByRole('link', { name: 'example.com/borsch' });
    expect(link).toHaveAttribute('href', 'https://example.com/borsch?a=1');
    expect(link).toHaveAttribute('target', '_blank');
    expect(screen.getByRole('region', { name: 'Заметка' })).toHaveTextContent('Бабушкин');
    const perServing = screen.getByRole('region', { name: 'На порцию' });
    expect(perServing).toHaveTextContent('Калории≈ 320 ккал');
    expect(perServing).toHaveTextContent('Белок≈ 18 г');
    expect(backLink()).toHaveTextContent('Рецепты');
  });

  it('shows a source that is no link as text', async () => {
    open(recipeRow('Щи', { source: 'Книга о супах, стр. 12' }));

    expect(await screen.findByRole('region', { name: 'Источник' })).toHaveTextContent(
      'Книга о супах, стр. 12',
    );
    expect(screen.queryByRole('link', { name: /Книга/ })).not.toBeInTheDocument();
  });

  it('shows the servings, with nothing to rescale, while it has no Ingredients', async () => {
    open(recipeRow('Щи', { servings: 6 }));

    expect(await screen.findByText('Порции')).toBeInTheDocument();
    expect(screen.getByText('6')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Больше порций' })).not.toBeInTheDocument();
  });

  it('with only a name shows no empty sections, and offers to fill it in', async () => {
    const user = userEvent.setup();
    const recipe = recipeRow('Сырники');
    const app = open(recipe);
    await screen.findByRole('heading', { level: 1, name: 'Сырники' });

    for (const name of ['Ингредиенты', 'Приготовление', 'Источник', 'Заметка', 'На порцию']) {
      expect(screen.queryByRole('region', { name })).not.toBeInTheDocument();
    }
    await user.click(screen.getByRole('link', { name: 'Заполнить рецепт' }));
    expect(app.location()).toBe(`/recipes/${recipe.id}/edit`);
  });

  it.each([
    ['its screen', ''],
    ['its form', '/edit'],
  ])('says so on %s when there is no such Recipe', async (_, screenPath) => {
    syncServer.seed('recipe', [recipeRow('Борщ')]);

    renderApp(`/recipes/6f1c0c9e-0000-4000-8000-000000000001${screenPath}`);

    expect(await screen.findByText('Такого рецепта нет')).toBeInTheDocument();
    expect(backLink()).toHaveTextContent('Рецепты');
  });

  it('moves to «Избранные» with «В избранные», and back with the same button', async () => {
    const recipe = borsch();
    const user = userEvent.setup();
    open(recipe);

    await user.click(await screen.findByRole('button', { name: 'В избранные' }));
    const back = await screen.findByRole('button', { name: 'Убрать из избранных' });
    await saved(recipe.id, { favourite: true });
    await user.click(back);

    expect(await screen.findByRole('button', { name: 'В избранные' })).toBeInTheDocument();
    await saved(recipe.id, { favourite: false });
    expect(syncServer.operations('recipe').map(({ fields }) => fields)).toEqual([
      { favourite: true },
      { favourite: false },
    ]);
  });

  it('follows the other Member making it a Favourite', async () => {
    const recipe = borsch();
    open(recipe);
    await screen.findByRole('button', { name: 'В избранные' });

    syncServer.change('recipe', recipe.id, { favourite: true });
    await announceChanges();

    expect(await screen.findByRole('button', { name: 'Убрать из избранных' })).toBeInTheDocument();
  });
});

describe('The servings stepper', () => {
  it('rescales the amounts shown and stores nothing', async () => {
    const eggs = ingredient('Яйца', { amount: 6 });
    const user = userEvent.setup();
    open(recipeRow('Омлет', { servings: 4, ingredients: [eggs, beef, salt] }));
    const servings = await screen.findByRole('group', { name: 'Порции' });
    const ingredients = screen.getByRole('region', { name: 'Ингредиенты' });
    expect(servings).toHaveTextContent('Порции4');
    expect(ingredients).toHaveTextContent('Яйца6Говядина500 гСольпо вкусу');

    await user.click(within(servings).getByRole('button', { name: 'Больше порций' }));

    expect(servings).toHaveTextContent('Порции5');
    expect(ingredients).toHaveTextContent('Яйца7,5Говядина625 гСольпо вкусу');

    const less = within(servings).getByRole('button', { name: 'Меньше порций' });
    for (let servingsLeft = 5; servingsLeft > 1; servingsLeft -= 1) await user.click(less);
    expect(ingredients).toHaveTextContent('Яйца1,5Говядина125 гСольпо вкусу');
    expect(less).toBeDisabled();
    expect(syncServer.operations('recipe')).toEqual([]);
  });

  it('starts over when the other Member changes the servings', async () => {
    const recipe = recipeRow('Омлет', { servings: 4, ingredients: [beef] });
    const user = userEvent.setup();
    open(recipe);
    await user.click(await screen.findByRole('button', { name: 'Больше порций' }));

    syncServer.change('recipe', recipe.id, { servings: 2 });
    await announceChanges();

    await waitFor(() => {
      expect(screen.getByRole('group', { name: 'Порции' })).toHaveTextContent('Порции2');
    });
    expect(screen.getByRole('region', { name: 'Ингредиенты' })).toHaveTextContent('500 г');
  });

  it('is not there without servings', async () => {
    open(recipeRow('Омлет', { ingredients: [beef] }));

    expect(await screen.findByRole('region', { name: 'Ингредиенты' })).toHaveTextContent('500 г');
    expect(screen.queryByRole('group', { name: 'Порции' })).not.toBeInTheDocument();
  });
});

/** Types over what the field `label` holds and leaves it. */
async function fill(user: UserEvent, label: string, text: string) {
  const field = await screen.findByLabelText(label);
  await user.clear(field);
  if (text !== '') await user.type(field, text);
  await user.tab();
}

describe('A Recipe’s form', () => {
  it('opens from «Изменить», and saves each field on its own', async () => {
    const recipe = recipeRow('Сырники');
    const user = userEvent.setup();
    const app = open(recipe);
    await user.click(await screen.findByRole('link', { name: 'Изменить' }));
    expect(app.location()).toBe(`/recipes/${recipe.id}/edit`);

    await fill(user, 'Название', ' Сырники из духовки ');
    await fill(user, 'Минуты', '40');
    await fill(user, 'Порции', '3');
    await user.click(screen.getByRole('switch', { name: 'Заготовка' }));
    await fill(user, 'Источник', 'Книга, стр. 12');
    await fill(user, 'Заметка', 'Творог сухой');
    await fill(user, '≈ Калории, ккал', '250');
    await fill(user, '≈ Белок, г', '20');

    await waitFor(() => {
      expect(syncServer.operations('recipe').map(({ fields }) => fields)).toEqual([
        { name: 'Сырники из духовки' },
        { minutes: 40 },
        { servings: 3 },
        { makeAhead: true },
        { source: 'Книга, стр. 12' },
        { note: 'Творог сухой' },
        { kcal: 250 },
        { protein: 20 },
      ]);
    });
    expect(backLink()).toHaveTextContent('Рецепт');
    expect(screen.getByLabelText('Название')).toHaveValue('Сырники из духовки');
  });

  it('clears an optional field left empty, but keeps the name', async () => {
    const recipe = borsch();
    const user = userEvent.setup();
    open(recipe, '/edit');

    await fill(user, 'Минуты', '');
    await fill(user, 'Заметка', '');
    await saved(recipe.id, { minutes: null, note: null });
    await fill(user, 'Название', '');

    expect(await screen.findByText('Заполните это поле')).toBeInTheDocument();
    expect(syncServer.row('recipe', recipe.id)).toMatchObject({ name: 'Борщ' });
  });

  it.each([
    ['Минуты', '1,5'],
    ['Минуты', 'час'],
    ['Порции', '0'],
    ['Порции', '101'],
    ['≈ Калории, ккал', '-1'],
    ['≈ Белок, г', '1001'],
  ])('refuses %s «%s», which the server wouldn’t take', async (label, text) => {
    const user = userEvent.setup();
    open(borsch(), '/edit');

    await fill(user, label, text);

    expect(await screen.findByText('Недопустимое значение')).toBeInTheDocument();
    expect(screen.getByLabelText(label)).toBeInvalid();
    expect(syncServer.operations('recipe')).toEqual([]);
  });

  it('adds an Ingredient with only a name, and one with everything', async () => {
    const recipe = recipeRow('Борщ');
    const user = userEvent.setup();
    open(recipe, '/edit');

    await user.click(await screen.findByRole('button', { name: 'Добавить ингредиент' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новый ингредиент' });
    expect(within(sheet).getByRole('button', { name: 'Готово' })).toBeDisabled();
    await user.type(within(sheet).getByLabelText('Название'), ' Соль {Enter}');
    await saved(recipe.id, { ingredients: [{ name: 'Соль', amount: null, unit: null }] });
    await user.click(await screen.findByRole('button', { name: 'Добавить ингредиент' }));
    const second = await screen.findByRole('dialog', { name: 'Новый ингредиент' });
    await user.type(within(second).getByLabelText('Название'), 'Сметана');
    await user.type(screen.getByLabelText('Количество'), '1,5');
    await user.type(screen.getByLabelText('Единица'), 'ст. л.');
    await user.type(screen.getByLabelText('Уточнение'), 'жирная');
    await user.click(screen.getByRole('button', { name: 'Готово' }));

    await saved(recipe.id, {
      ingredients: [
        { name: 'Соль', remark: null },
        { name: 'Сметана', amount: 1.5, unit: 'ст. л.', remark: 'жирная' },
      ],
    });
    expect(await screen.findByRole('list', { name: 'Ингредиенты' })).toHaveTextContent(
      'СольСметанажирная1,5 ст. л.',
    );
  });

  it.each(['много', '0', '-2'])('refuses the amount «%s», leaving the sheet open', async (text) => {
    const user = userEvent.setup();
    open(borsch(), '/edit');
    await user.click(await screen.findByRole('button', { name: /^Лук/ }));
    const amount = await screen.findByLabelText('Количество');
    await user.clear(amount);
    await user.type(amount, text);

    await user.click(screen.getByRole('button', { name: 'Готово' }));

    expect(await screen.findByText('Недопустимое значение')).toBeInTheDocument();
    expect(syncServer.operations('recipe')).toEqual([]);
  });

  it.each([
    ['ингредиент', 'Название', 100],
    ['ингредиент', 'Единица', 20],
    ['ингредиент', 'Уточнение', 200],
    ['шаг', 'Что сделать', 4000],
  ])('refuses a new %s with «%s» over %i characters', async (what, label, max) => {
    const user = userEvent.setup();
    open(recipeRow('Борщ'), '/edit');
    await user.click(await screen.findByRole('button', { name: `Добавить ${what}` }));
    const sheet = await screen.findByRole('dialog');
    if (label !== 'Название' && what === 'ингредиент') {
      await user.type(within(sheet).getByLabelText('Название'), 'Лук');
    }
    await user.click(within(sheet).getByLabelText(label));
    await user.paste('щ'.repeat(max + 1));

    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(await within(sheet).findByText('Слишком длинно')).toBeInTheDocument();
    expect(within(sheet).getByLabelText(label)).toBeInvalid();
    expect(syncServer.operations('recipe')).toEqual([]);
  });

  it('takes a hundred Ingredients and no more', async () => {
    const many = Array.from({ length: 99 }, (_, n) => ingredient(`Ингредиент ${String(n)}`));
    const user = userEvent.setup();
    open(recipeRow('Рагу', { ingredients: many }), '/edit');

    await user.click(await screen.findByRole('button', { name: 'Добавить ингредиент' }));
    const sheet = await screen.findByRole('dialog');
    await user.type(within(sheet).getByLabelText('Название'), 'Соль{Enter}');

    expect(await screen.findByText('Больше 100 добавить нельзя.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Добавить ингредиент' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Добавить шаг' })).toBeInTheDocument();
  });

  it('changes an Ingredient in its place, and sends nothing when nothing changed', async () => {
    const recipe = borsch();
    const user = userEvent.setup();
    open(recipe, '/edit');

    await user.click(await screen.findByRole('button', { name: /^Лук/ }));
    await user.click(await screen.findByRole('button', { name: 'Готово' }));
    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    await user.click(screen.getByRole('button', { name: /^Лук/ }));
    const amount = await screen.findByLabelText('Количество');
    expect(amount).toHaveValue('2');
    await user.clear(amount);
    await user.type(amount, '3{Enter}');

    await saved(recipe.id, { ingredients: [{ ...onion, amount: 3 }, beef, salt] });
    expect(syncServer.operations('recipe')).toHaveLength(1);
  });

  it('keeps an amount finer than it shows when only the name changes', async () => {
    const third = ingredient('Молоко', { amount: 0.33333, unit: 'л' });
    const recipe = recipeRow('Блины', { ingredients: [third] });
    const user = userEvent.setup();
    open(recipe, '/edit');

    await user.click(await screen.findByRole('button', { name: /^Молоко/ }));
    expect(await screen.findByLabelText('Количество')).toHaveValue('0,333');
    const sheet = screen.getByRole('dialog', { name: 'Ингредиент' });
    await user.type(within(sheet).getByLabelText('Название'), ' 3,2%{Enter}');

    await saved(recipe.id, { ingredients: [{ ...third, name: 'Молоко 3,2%' }] });
  });

  it('reorders the Ingredients with the keyboard, and removes one after asking', async () => {
    const recipe = borsch();
    const user = userEvent.setup();
    open(recipe, '/edit');
    const section = await screen.findByRole('region', { name: 'Ингредиенты' });

    await user.click(within(section).getByRole('button', { name: 'Изменить' }));
    screen.getByRole('button', { name: 'Переместить «Соль»' }).focus();
    await user.keyboard('[Space][ArrowUp][ArrowUp][Space]');
    await saved(recipe.id, { ingredients: [salt, onion, beef] });

    await user.click(await screen.findByRole('button', { name: 'Удалить «Лук»' }));
    expect(syncServer.row('recipe', recipe.id)).toMatchObject({ ingredients: [{}, {}, {}] });
    await user.click(
      within(await screen.findByRole('dialog', { name: 'Удалить «Лук» из рецепта?' })).getByRole(
        'button',
        { name: 'Удалить' },
      ),
    );
    await saved(recipe.id, { ingredients: [salt, beef] });
  });

  it('adds, changes, reorders and removes steps', async () => {
    const recipe = borsch();
    const user = userEvent.setup();
    open(recipe, '/edit');

    await user.click(await screen.findByRole('button', { name: 'Добавить шаг' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новый шаг' });
    expect(within(sheet).getByRole('button', { name: 'Готово' })).toBeDisabled();
    await user.type(within(sheet).getByLabelText('Что сделать'), 'Настоять.');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
    await saved(recipe.id, { steps: [boil, serve, { text: 'Настоять.' }] });

    await user.click(await screen.findByRole('button', { name: /^Подать/ }));
    const text = await screen.findByLabelText('Что сделать');
    await user.clear(text);
    await user.type(text, 'Подать горячим.');
    await user.click(screen.getByRole('button', { name: 'Готово' }));
    const hot = { ...serve, text: 'Подать горячим.' };
    await saved(recipe.id, { steps: [boil, hot, {}] });

    const section = screen.getByRole('region', { name: 'Приготовление' });
    await user.click(within(section).getByRole('button', { name: 'Изменить' }));
    screen.getByRole('button', { name: 'Переместить «Подать горячим.»' }).focus();
    await user.keyboard('[Space][ArrowUp][Space]');
    await saved(recipe.id, { steps: [hot, boil, {}] });
    await user.click(await screen.findByRole('button', { name: 'Удалить «Настоять.»' }));
    await user.click(
      within(await screen.findByRole('dialog', { name: 'Удалить этот шаг?' })).getByRole('button', {
        name: 'Удалить',
      }),
    );
    await saved(recipe.id, { steps: [hot, boil] });
  });
});

describe('Deleting a Recipe', () => {
  it('asks first, then goes back to the Recipes without it', async () => {
    const recipe = borsch();
    syncServer.seed('recipe', [recipeRow('Щи')]);
    const user = userEvent.setup();
    const app = open(recipe, '/edit');

    await user.click(await screen.findByRole('button', { name: 'Удалить рецепт' }));
    const question = await screen.findByRole('dialog', { name: 'Удалить рецепт „Борщ“?' });
    await user.click(within(question).getByRole('button', { name: 'Отменить' }));
    expect(syncServer.operations('recipe')).toEqual([]);
    await user.click(screen.getByRole('button', { name: 'Удалить рецепт' }));
    await user.click(
      within(await screen.findByRole('dialog', { name: 'Удалить рецепт „Борщ“?' })).getByRole(
        'button',
        { name: 'Удалить' },
      ),
    );

    await waitFor(async () => {
      expect(await recipeRows('Сохранённые')).toEqual(['Щи']);
    });
    expect(app.location()).toBe('/recipes');
    await waitFor(() => {
      expect(syncServer.row('recipe', recipe.id)).toBeUndefined();
    });
  });
});

describe('Offline', () => {
  it('keeps both changes of two devices to different fields, after a restart too', async () => {
    const recipe = borsch();
    const user = userEvent.setup();
    const app = open(recipe, '/edit');
    await screen.findByLabelText('Минуты');
    syncServer.goOffline();

    await fill(user, 'Минуты', '45');
    await app.router.navigate(`/recipes/${recipe.id}`);
    await user.click(await screen.findByRole('button', { name: 'В избранные' }));
    await screen.findByRole('button', { name: 'Убрать из избранных' });
    app.unmount();
    syncServer.change('recipe', recipe.id, { note: 'Со сметаной', servings: 6 });

    renderApp(`/recipes/${recipe.id}`, { offline: true });
    expect(await screen.findByText('45 мин · Заготовка')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Убрать из избранных' })).toBeInTheDocument();
    syncServer.goOnline();
    reconnect();

    await saved(recipe.id, { minutes: 45, favourite: true, note: 'Со сметаной', servings: 6 });
    expect(await screen.findByText('Со сметаной')).toBeInTheDocument();
    expect(screen.getByText('45 мин · Заготовка')).toBeInTheDocument();
  });

  it('deletes a Recipe, and a delete by the other Member wins over a change here', async () => {
    const [mine, theirs] = [recipeRow('Борщ'), recipeRow('Щи')];
    syncServer.seed('recipe', [mine, theirs]);
    const user = userEvent.setup();
    const app = renderApp(`/recipes/${mine.id}/edit`);
    await screen.findByRole('button', { name: 'Удалить рецепт' });
    syncServer.goOffline();

    await user.click(screen.getByRole('button', { name: 'Удалить рецепт' }));
    await user.click(await screen.findByRole('button', { name: 'Удалить' }));
    await waitFor(async () => {
      expect(await recipeRows('Сохранённые')).toEqual(['Щи']);
    });
    await app.router.navigate(`/recipes/${theirs.id}/edit`);
    await fill(user, 'Минуты', '30');
    syncServer.change('recipe', theirs.id, 'deleted');
    await app.router.navigate('/recipes');
    await waitFor(async () => {
      expect(await recipeRows('Сохранённые')).toEqual(['Щи30 мин']);
    });

    syncServer.goOnline();
    reconnect();

    expect(await screen.findByText('Сюда попадает всё, что вы сохраняете.')).toBeInTheDocument();
    expect(syncServer.row('recipe', mine.id)).toBeUndefined();
  });
});
