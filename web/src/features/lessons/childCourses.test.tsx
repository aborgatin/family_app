import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { anna, masha, petya } from '@/test/fixtures';
import { courseRow, scheduleRow, setUpLessonsTests } from '@/test/lessons';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';

// «Занятия» on the Child page (spec #330, ticket #341): that Child's Courses and «Добавить занятие».

setUpLessonsTests();

const ADD = 'Добавить занятие';

async function coursesSection() {
  return within(await screen.findByRole('region', { name: 'Занятия' }));
}

/** Waits until the section has these rows, top to bottom, then «Добавить занятие». */
async function expectRows(expected: string[]) {
  const section = await coursesSection();
  await waitFor(() => {
    expect(section.getByRole('button', { name: ADD })).toBeInTheDocument();
    expect(section.queryAllByRole('link').map((row) => row.textContent)).toEqual(expected);
  });
}

describe('«Занятия» on the Child page', () => {
  it('has this Child’s Courses by name, between «Медкарта» and «Списки»', async () => {
    const swimming = courseRow('Плавание', { alreadyPaid: 4 });
    const english = courseRow('Английский');
    const chess = courseRow('Шахматы', { childId: petya.id });
    const ceramics = courseRow('Керамика', { childId: null, memberId: anna.id });
    syncServer.seed('course', [swimming, chess, ceramics, english]);
    // Плавание: Tuesdays 1, 8, 15 and 22 December used up four Lessons, all paid for.
    syncServer.seed('course_schedule', [
      scheduleRow(swimming.id, [2]),
      scheduleRow(english.id, [3]),
    ]);
    renderApp(`/children/${masha.id}`);

    await expectRows(['Английскийсрдолг 4', 'Плаваниевт0 уроков']);
    const sections = within(screen.getByRole('main'))
      .getAllByRole('region')
      .map((section) => section.getAttribute('aria-label') ?? section.textContent);
    expect(sections).toHaveLength(4);
    expect(sections[1]).toContain('Медкарта');
    expect(sections[2]).toContain('Занятия');
    expect(sections[3]).toContain('Списки');
  });

  it('opens a Course, whose back goes to this Child page', async () => {
    const user = userEvent.setup();
    const swimming = courseRow('Плавание');
    syncServer.seed('course', [swimming]);
    const app = renderApp(`/children/${masha.id}`);
    await expectRows(['Плаваниебез расписания0 уроков']);

    await user.click((await coursesSection()).getByRole('link', { name: /Плавание/ }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Плавание' })).toBeInTheDocument();
    expect(app.location()).toBe(`/lessons/${swimming.id}`);

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: 'Маша' }));
    expect(app.location()).toBe(`/children/${masha.id}`);
  });

  it('is back once a Course opened from it is deleted', async () => {
    const user = userEvent.setup();
    const swimming = courseRow('Плавание');
    syncServer.seed('course', [swimming, courseRow('Английский')]);
    const app = renderApp(`/children/${masha.id}`);
    await user.click(await screen.findByRole('link', { name: /^Плавание/ }));
    await user.click(await screen.findByRole('button', { name: 'Изменить' }));
    await user.click(await screen.findByRole('button', { name: 'Удалить занятие' }));
    await user.click(await screen.findByRole('button', { name: 'Удалить' }));

    await waitFor(() => {
      expect(app.location()).toBe(`/children/${masha.id}`);
    });
    await expectRows(['Английскийбез расписания0 уроков']);
  });

  it('has only «Добавить занятие» without Courses, a Member’s own not shown', async () => {
    syncServer.seed('course', [
      courseRow('Шахматы'),
      courseRow('Керамика', { childId: null, memberId: anna.id }),
    ]);
    renderApp(`/children/${petya.id}`);

    await expectRows([]);
  });

  it('leaves out a finished Course, also one finished while it is open', async () => {
    const swimming = courseRow('Плавание');
    syncServer.seed('course', [
      swimming,
      courseRow('Английский'),
      courseRow('Музыка', { finishedDay: '2026-12-20' }),
    ]);
    renderApp(`/children/${masha.id}`);
    await expectRows(['Английскийбез расписания0 уроков', 'Плаваниебез расписания0 уроков']);

    syncServer.change('course', swimming.id, { finishedDay: '2026-12-25' });
    await announceChanges();
    await expectRows(['Английскийбез расписания0 уроков']);
  });

  it('doesn’t offer to add one before the first pull', async () => {
    const release = syncServer.holdPulls();
    // The Child is known from before the app had Courses.
    await upgradeStoreFrom(25, async (older) => {
      await older.table('child').put(masha);
      await older.table('meta').put({ key: 'version', value: 100 });
    });
    syncServer.seed('course', [courseRow('Плавание')]);
    renderApp(`/children/${masha.id}`);

    const section = await coursesSection();
    expect(section.getByText('Загрузка…')).toBeInTheDocument();
    expect(section.queryByRole('button', { name: ADD })).not.toBeInTheDocument();
    release();
    await expectRows(['Плаваниебез расписания0 уроков']);
  });

  it('adds a Course for this Child, already chosen, offline too', async () => {
    const user = userEvent.setup();
    const first = renderApp(`/children/${petya.id}`);
    await expectRows([]);
    syncServer.goOffline();

    await user.click((await coursesSection()).getByRole('button', { name: ADD }));
    const sheet = within(await screen.findByRole('dialog', { name: 'Новое занятие' }));
    await waitFor(() => {
      expect(sheet.getByRole('combobox', { name: 'Кто занимается' })).toHaveDisplayValue('Петя');
    });
    await user.type(sheet.getByRole('textbox', { name: 'Название' }), 'Шахматы');
    await user.click(sheet.getByRole('button', { name: 'Суббота' }));
    await user.click(sheet.getByRole('button', { name: 'Готово' }));
    await expectRows(['Шахматысб0 уроков']);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    first.unmount();

    renderApp(`/children/${petya.id}`, { offline: true });
    await expectRows(['Шахматысб0 уроков']);
    expect(syncServer.operations('course')).toEqual([]);

    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('course')).toMatchObject([
        { name: 'Шахматы', childId: petya.id, memberId: null },
      ]);
    });
  });
});
