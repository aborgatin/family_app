import { CONTROL_FOCUS } from './fieldFocus';

/** The pill of a chip in a row of them (`FilterChips`, `RemovableChips`). */
export const CHIP =
  'inline-flex items-center rounded-full text-subhead pointer-coarse:h-8 pointer-fine:h-7';

/** The button of such a chip: on touch it reaches 6px past the 32px pill, above and below. */
export const CHIP_BUTTON =
  'relative cursor-pointer pointer-coarse:after:absolute pointer-coarse:after:inset-x-0 ' +
  `pointer-coarse:after:-inset-y-1.5 ${CONTROL_FOCUS}`;
