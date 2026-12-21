import { LIST_KINDS, type ListKind } from './listTypes';

/** The `localStorage` key of the List kind «Списки» shows on this device. */
const KEY = 'family-app.lists-kind';

/** The List kind «Списки» last showed on this device; «Покупки» the first time. */
export function readListsKind(): ListKind {
  try {
    const stored = localStorage.getItem(KEY);
    return LIST_KINDS.find((kind) => kind === stored) ?? 'SHOPPING';
  } catch {
    return 'SHOPPING';
  }
}

/** Keeps the List kind «Списки» shows for the next visit on this device. */
export function storeListsKind(kind: ListKind) {
  try {
    localStorage.setItem(KEY, kind);
  } catch {
    // Storage blocked: «Списки» opens on «Покупки» next time.
  }
}
