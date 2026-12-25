import { expect, it } from 'vitest';
import { localStore } from './localStore';
import { writeRows } from './rows';

// `writeRows` on the local store itself; what the features do with it is tested through their screens.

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
