/** Whether `later` comes after `earlier` in the document. */
export function isAfter(later: Node, earlier: Node): boolean {
  return (earlier.compareDocumentPosition(later) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0;
}

/**
 * Calls `look` after every change of the page, with the nodes added by it (also those gone again
 * by then), until the returned function is called: what shows only for a moment.
 */
export function watchPage(look: (added: readonly Node[]) => void): () => void {
  const observer = new MutationObserver((records) => {
    look(records.flatMap(({ addedNodes }) => [...addedNodes]));
  });
  observer.observe(document.body, { childList: true, subtree: true, characterData: true });
  return () => {
    observer.disconnect();
  };
}
