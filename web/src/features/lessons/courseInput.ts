import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import { formatNumber, parseDecimal, type Currency } from '@/shared/numbers';
import type { IconPicture, IconValue, Weekday } from '@/shared/ui';
import {
  courseIcon,
  DEFAULT_COURSE_ICON,
  type Course,
  type CourseDetails,
  type DueAt,
} from './courseRows';

const HIGHEST_SUM = 1_000_000;

/** What `CourseFields` holds: the fields «Новое занятие» and «Изменить» share, as typed. */
export interface CourseInput {
  name: string;
  icon: IconValue<IconPicture>;
  weekdays: readonly Weekday[];
  packageLessons: number;
  /** The Package's sum as typed; blank for none. */
  sum: string;
  currency: Currency;
  dueAt: DueAt;
}

/** The fields of a Course both forms write. */
export type SharedDetails = Omit<CourseDetails, 'alreadyPaid'>;

export type SharedField = 'name' | 'packageSum';

/** A new Course's fields until the Member changes them. */
export const NEW_COURSE_INPUT: CourseInput = {
  name: '',
  icon: DEFAULT_COURSE_ICON,
  weekdays: [],
  packageLessons: 8,
  sum: '',
  currency: 'EUR',
  dueAt: 'FIRST_UNPAID',
};

/** A Course's fields as they are, with the weekdays in force today. */
export function courseInput(course: Course & { weekdays: readonly Weekday[] }): CourseInput {
  return {
    name: course.name,
    icon: courseIcon(course),
    weekdays: course.weekdays,
    packageLessons: course.packageLessons,
    sum: course.packageSum === null ? '' : formatNumber(course.packageSum),
    currency: course.packageCurrency,
    dueAt: course.dueAt,
  };
}

/** An error key per field that isn't right; empty when all are. */
export function inputErrors({ name, sum }: CourseInput): FieldMessages<SharedField> {
  return {
    ...(name.trim() === '' && { name: fieldMessageKey('required') }),
    ...(parseSum(sum) === undefined && { packageSum: 'lessons.sumInvalid' }),
  };
}

/** The fields to save, once `inputErrors` finds none. */
export function detailsOf(input: CourseInput): SharedDetails {
  return {
    name: input.name.trim(),
    icon: input.icon.icon,
    iconColor: input.icon.color,
    packageLessons: input.packageLessons,
    packageSum: parseSum(input.sum) ?? null,
    packageCurrency: input.currency,
    dueAt: input.dueAt,
  };
}

/**
 * The sum as typed, above 0 and up to 1 000 000 with two decimals; `null` when blank, `undefined`
 * for any other.
 */
function parseSum(text: string): number | null | undefined {
  if (text.trim() === '') return null;
  const sum = parseDecimal(text);
  if (sum === undefined || sum <= 0 || sum > HIGHEST_SUM) return undefined;
  return Number(sum.toFixed(2)) === sum ? sum : undefined;
}
