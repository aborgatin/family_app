/**
 * The one rule for comparing Ingredient names: two are the same when their keys are. It ignores
 * case, spaces around and ё/е. Search finds by the key too, in Recipes' names and Links'
 * texts as well. The server's `ItemNames.key` is the same rule, run on the same cases
 * (`cases/ingredientNames.json`).
 */
export function ingredientKey(name: string): string {
  // NFC: ё may come as е with a combining diaeresis.
  return name.normalize('NFC').trim().toLowerCase().replaceAll('ё', 'е');
}
