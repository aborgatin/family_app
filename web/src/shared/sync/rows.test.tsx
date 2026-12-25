import { render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { makeUnreadable } from '@/test/unreadableTable';
import { localStore, type Row } from './localStore';
import { useRows, useRowsWith, writeRows } from './rows';

// The rows of a table found by an index of it (#308), and all of them when they can't be read
// (#316); a change made only here (#315).

const shown: string[] = [];

function Rows({ linkId }: { linkId: string }) {
  const rows = useRowsWith('kept_page', 'linkId', linkId);
  const text = `${linkId}: ${rows?.map(({ id }) => id).join() ?? 'not read'}`;
  shown.push(text);
  return <p>{text}</p>;
}

afterEach(() => {
  vi.restoreAllMocks();
});

beforeEach(async () => {
  shown.length = 0;
  await localStore.rows('kept_page').bulkPut([
    { id: 'p1', linkId: 'a' },
    { id: 'p2', linkId: 'b' },
  ]);
});

it('gives only the rows with the value, and those written later', async () => {
  render(<Rows linkId="a" />);
  expect(await screen.findByText('a: p1')).toBeInTheDocument();

  await localStore.rows('kept_page').put({ id: 'p3', linkId: 'a' });

  expect(await screen.findByText('a: p1,p3')).toBeInTheDocument();
});

it('never gives one value’s rows for another', async () => {
  const { rerender } = render(<Rows linkId="a" />);
  await screen.findByText('a: p1');

  rerender(<Rows linkId="b" />);

  expect(await screen.findByText('b: p2')).toBeInTheDocument();
  expect(shown).toContain('b: not read');
  expect(shown).not.toContain('b: p1');
});

it('changes a row as the server is expected to, sending nothing of it, and makes none', async () => {
  await localStore.rows('link').put({ id: 'a', title: 'Дюна', keptPosts: 3 });

  await writeRows([
    { table: 'kept_page', id: 'p1', delete: true },
    { table: 'link', id: 'a', expected: { keptPosts: null } },
    { table: 'link', id: 'gone', expected: { keptPosts: null } },
  ]);

  expect(await localStore.rows('link').toArray()).toEqual([
    { id: 'a', title: 'Дюна', keptPosts: null },
  ]);
  expect(await localStore.outbox.toArray()).toMatchObject([
    { table: 'kept_page', id: 'p1', op: 'delete' },
  ]);
});

const NONE: Row[] = [];

function AllRows() {
  const rows = useRows('kept_page', NONE);
  return <p>{rows === undefined ? 'not read' : `all: ${rows.map(({ id }) => id).join()}`}</p>;
}

it('gives what to do without when the rows can’t be read', async () => {
  makeUnreadable('kept_page');
  render(<AllRows />);

  expect(await screen.findByText('all:')).toBeInTheDocument();
});

it('keeps the rows it has when a later read fails', async () => {
  render(<AllRows />);
  await screen.findByText('all: p1,p2');
  const reads = makeUnreadable('kept_page');

  // In a transaction, as a pull writes: Dexie then reads the table again.
  const table = localStore.rows('kept_page');
  await localStore.transaction('rw', table, () => table.put({ id: 'p3', linkId: 'a' }));
  await waitFor(() => {
    expect(reads).toHaveBeenCalled();
  });

  expect(await screen.findByText('all: p1,p2')).toBeInTheDocument();
});
