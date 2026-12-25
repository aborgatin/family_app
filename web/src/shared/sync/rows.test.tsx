import { render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { makeUnreadable } from '@/test/unreadableTable';
import { localStore, storeVersion, type Row } from './localStore';
import { deleteRow, usePulledRows, useRows, useRowsWith, writeRows } from './rows';

// The rows of a table found by an index of it (#308), and all of them when they can't be read
// (#316); what the server records in another row with a delete (#315), and what it asks about one
// (#336). What the features do with them is tested through their screens.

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

function PulledRows() {
  const rows = usePulledRows('kept_page');
  return <p>{rows === undefined ? 'not pulled' : `pulled: ${rows.map(({ id }) => id).join()}`}</p>;
}

it('gives the rows once a pull brought them, and again as one is deleted here', async () => {
  await localStore.rows('kept_page').clear();
  render(<PulledRows />);
  expect(await screen.findByText('not pulled')).toBeInTheDocument();

  // As the engine writes a pull.
  await localStore.transaction('rw', [localStore.rows('kept_page'), localStore.meta], async () => {
    await localStore.rows('kept_page').bulkPut([
      { id: 'p1', linkId: 'a' },
      { id: 'p2', linkId: 'b' },
    ]);
    await storeVersion(1);
  });
  expect(await screen.findByText('pulled: p1,p2')).toBeInTheDocument();
  await deleteRow('kept_page', 'p1');

  expect(await screen.findByText('pulled: p2')).toBeInTheDocument();
});

it('deletes a row with what the server records in another one, and makes no such row', async () => {
  await localStore.rows('link').put({ id: 'a', title: 'Дюна', keptPosts: 3 });
  const fields = { keptPosts: null };

  await deleteRow('kept_page', 'p1', { records: { table: 'link', id: 'a', fields } });
  await deleteRow('kept_page', 'p2', { records: { table: 'link', id: 'gone', fields } });

  expect(await localStore.rows('kept_page').toArray()).toEqual([]);
  expect(await localStore.rows('link').toArray()).toEqual([
    { id: 'a', title: 'Дюна', keptPosts: null },
  ]);
  expect(await localStore.outbox.toArray()).toMatchObject([
    { table: 'kept_page', id: 'p1', op: 'delete' },
    { table: 'kept_page', id: 'p2', op: 'delete' },
  ]);
});

it('a delete goes to the Outbox with the fields the server asks about it, a plain one without', async () => {
  const table = 'course_schedule';
  await localStore.rows(table).bulkPut([{ id: 'to-come' }, { id: 'other' }, { id: 'stays' }]);

  await writeRows([
    { table, id: 'to-come', delete: true, fields: { changedOn: '2026-12-25' } },
    { table, id: 'other', delete: true },
  ]);

  expect(await localStore.rows(table).toArray()).toEqual([{ id: 'stays' }]);
  const sent = await localStore.outbox.orderBy('seq').toArray();
  expect(sent.map(({ table, id, op, fields }) => ({ table, id, op, fields }))).toEqual([
    { table, id: 'to-come', op: 'delete', fields: { changedOn: '2026-12-25' } },
    { table, id: 'other', op: 'delete' },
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
