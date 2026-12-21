import { deviceValue } from '@/shared/deviceStorage';
import { LIST_KINDS, type ListKind } from './listTypes';

/** The List kind «Списки» shows on this device. */
const stored = deviceValue('family-app.lists-kind');

/** The List kind «Списки» last showed on this device; «Покупки» the first time. */
export function readListsKind(): ListKind {
  const kind = stored.read();
  return LIST_KINDS.find((value) => value === kind) ?? 'SHOPPING';
}

/** Keeps the List kind «Списки» shows for the next visit on this device. */
export function storeListsKind(kind: ListKind) {
  stored.write(kind);
}
