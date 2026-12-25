import { useState, type ReactNode } from 'react';
import { NewCourseSheet } from './NewCourseSheet';
import { newCourseId, type useCourses } from './useCourses';

/**
 * «Новое занятие» opened from a screen («Занятия», a Child page): `open` opens it with a new
 * Course's id, made once per opening (S3); `sheet` is the open sheet, to render, or nothing. With
 * `childId` that Child is already chosen.
 */
export function useNewCourseSheet(
  create: ReturnType<typeof useCourses>['create'],
  { childId }: { childId?: string } = {},
): { open: () => void; sheet: ReactNode } {
  const [addingId, setAddingId] = useState<string>();
  const sheet = addingId !== undefined && (
    <NewCourseSheet
      key={addingId}
      id={addingId}
      childId={childId}
      create={create}
      onClose={() => {
        setAddingId(undefined);
      }}
    />
  );
  return {
    open: () => {
      setAddingId(newCourseId());
    },
    sheet,
  };
}
