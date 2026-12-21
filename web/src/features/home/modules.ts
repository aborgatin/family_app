import { GOALS_PATH } from '@/features/goals';
import { IDEAS_PATH } from '@/features/ideas';
import { MY_CARD_PATH } from '@/features/medical';
import type { IconColor, IconName } from '@/shared/ui';

/** A module of the app, as a tile in Home «Разделы» (spec #208 "«Разделы»"). */
export type Module = {
  id: string;
  /** i18n key of the tile's label. */
  label: string;
  icon: IconName;
  color: IconColor;
} & (
  | {
      /** Its screen. */
      path: string;
    }
  | {
      /** Not shipped yet: i18n key of the toast saying what it will be. Shipping it gives it a `path`. */
      soon: string;
    }
);

/** The modules in their tile order: the live ones, then the upcoming ones. */
export const MODULES = [
  {
    id: 'medical',
    label: 'home.modules.medical',
    icon: 'heartPulse',
    color: 'red',
    path: MY_CARD_PATH,
  },
  { id: 'goals', label: 'home.modules.goals', icon: 'target', color: 'orange', path: GOALS_PATH },
  {
    id: 'ideas',
    label: 'home.modules.ideas',
    icon: 'lightbulb',
    color: 'purple',
    path: IDEAS_PATH,
  },
  {
    id: 'links',
    label: 'home.modules.links',
    icon: 'link',
    color: 'indigo',
    soon: 'home.soon.links',
  },
  {
    id: 'recipes',
    label: 'home.modules.recipes',
    icon: 'chefHat',
    color: 'green',
    soon: 'home.soon.recipes',
  },
  {
    id: 'trips',
    label: 'home.modules.trips',
    icon: 'luggage',
    color: 'teal',
    soon: 'home.soon.trips',
  },
] as const satisfies readonly Module[];

/** A module's id. */
export type ModuleId = (typeof MODULES)[number]['id'];
