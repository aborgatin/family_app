import type { ParseKeys } from 'i18next';
import { GOALS_PATH } from '@/features/goals';
import { IDEAS_PATH } from '@/features/ideas';
import { LESSONS_PATH } from '@/features/lessons';
import { LINKS_PATH } from '@/features/links';
import { LISTS_PATH } from '@/features/lists';
import { MY_CARD_PATH } from '@/features/medical';
import { RECIPES_PATH } from '@/features/recipes';
import type { IconColor, IconName } from '@/shared/ui';

/** A module of the app, as a tile in Home «Разделы» (spec #208 "«Разделы»"). */
export type Module = {
  /** Also what a Member's choice about it is stored under: never changes. */
  id: string;
  /** i18n key of the tile's label. */
  label: ParseKeys;
  icon: IconName;
  color: IconColor;
} & (
  | {
      /**
       * `live`: on every Member's Home unless they hide it. `trial`: being tried out, off until a
       * Member turns it on, marked «Пробуем» on the screen «Главный экран»; making it `live` shows it to
       * everyone who never chose. The rules for a trial Module: frontend.md "Trial Modules".
       */
      state: 'live' | 'trial';
      /** Its screen. */
      path: string;
    }
  | {
      /** Not shipped yet, shown greyed. Shipping it makes it `trial` or `live`, with a `path`. */
      state: 'upcoming';
      /** i18n key of the toast saying what it will be. */
      soon: ParseKeys;
    }
);

/** The Modules in the app's own order: the live ones, those being tried out, then those to come. */
const CATALOG = [
  {
    id: 'lists',
    label: 'home.modules.lists',
    icon: 'lists',
    color: 'blue',
    state: 'live',
    path: LISTS_PATH,
  },
  {
    id: 'medical',
    label: 'home.modules.medical',
    icon: 'heartPulse',
    color: 'red',
    state: 'live',
    path: MY_CARD_PATH,
  },
  {
    id: 'goals',
    label: 'home.modules.goals',
    icon: 'target',
    color: 'orange',
    state: 'live',
    path: GOALS_PATH,
  },
  {
    id: 'ideas',
    label: 'home.modules.ideas',
    icon: 'lightbulb',
    color: 'purple',
    state: 'live',
    path: IDEAS_PATH,
  },
  {
    id: 'lessons',
    label: 'home.modules.lessons',
    icon: 'study',
    color: 'pink',
    state: 'live',
    path: LESSONS_PATH,
  },
  {
    id: 'links',
    label: 'home.modules.links',
    icon: 'link',
    color: 'indigo',
    state: 'trial',
    path: LINKS_PATH,
  },
  {
    id: 'recipes',
    label: 'home.modules.recipes',
    icon: 'chefHat',
    color: 'green',
    state: 'trial',
    path: RECIPES_PATH,
  },
  {
    id: 'trips',
    label: 'home.modules.trips',
    icon: 'luggage',
    color: 'teal',
    state: 'upcoming',
    soon: 'home.soon.trips',
  },
] as const satisfies readonly Module[];

/** A Module's id. */
export type ModuleId = (typeof CATALOG)[number]['id'];

/** The Modules in the app's own order, the one for a Member who set none. */
export const MODULES: readonly (Module & { id: ModuleId })[] = CATALOG;
