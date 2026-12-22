import type { ParseKeys } from 'i18next';
import { useHomeChoices, type Choosable } from './useHomeChoices';

/** A Home block's id. */
export type HomeBlockId = 'modules' | 'today' | 'pinned';

/** A Home block (GLOSSARY): a part of Home that a Member can hide and move. */
interface HomeBlock extends Choosable {
  /** Also in what a Member's choice about it is stored under: never changes. */
  id: HomeBlockId;
  /** i18n key of its header on Home. */
  label: ParseKeys;
}

/**
 * The Home blocks in the app's own order, the one for a Member who set none. Their choices are
 * stored beside the Modules', so `block:` keeps a block's code apart from every Module's id.
 */
const HOME_BLOCKS: readonly HomeBlock[] = (
  [
    { id: 'modules', label: 'home.sections' },
    { id: 'today', label: 'home.today.title' },
    { id: 'pinned', label: 'lists.pin.title' },
  ] as const
).map((block) => ({ ...block, code: `block:${block.id}`, shownByDefault: true }));

/** The Home blocks as this Member chose them, and every change to them (`useHomeChoices`). */
export function useHomeBlocks() {
  return useHomeChoices(HOME_BLOCKS);
}
