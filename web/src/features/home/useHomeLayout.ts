import { useHomeBlocks } from './homeBlocks';
import type { Chosen, HomeChoices } from './useHomeChoices';
import { useModules } from './useModules';

/** `choices` with some changed, every one keeping its place. */
function withItems<T>(
  choices: HomeChoices<T>,
  change: (item: Chosen<T>) => Chosen<T>,
): HomeChoices<T> {
  return { ...choices, items: choices.items?.map(change) };
}

/**
 * The Home blocks and the Modules as Home shows them: the Member's choices (`useHomeBlocks`,
 * `useModules`), keeping a way to every List and to a new one. There are two, the tile «Списки» (in
 * the block «Разделы») and the block «Закреплённые» with its header's icons, and the last one left
 * is `locked`: it can't be switched off. With both hidden all the same (on two devices),
 * «Закреплённые» shows.
 */
export function useHomeLayout() {
  const blocks = useHomeBlocks();
  const modules = useModules();
  const shown = (items: readonly { id: string; shown: boolean }[] | undefined, id: string) =>
    items?.find((item) => item.id === id)?.shown === true;
  const tile = shown(blocks.items, 'modules') && shown(modules.items, 'lists');
  const tileOnly = tile && !shown(blocks.items, 'pinned');
  // Nothing until both are read: without the Modules «Закреплённые» would flash.
  const read = blocks.items !== undefined && modules.items !== undefined;
  return {
    blocks: withItems(read ? blocks : { ...blocks, items: undefined }, (block) => {
      if (block.id === 'pinned' && !tile) return { ...block, shown: true, locked: true };
      return block.id === 'modules' && tileOnly ? { ...block, locked: true } : block;
    }),
    modules: withItems(read ? modules : { ...modules, items: undefined }, (module) =>
      module.id === 'lists' && tileOnly ? { ...module, locked: true } : module,
    ),
  };
}
