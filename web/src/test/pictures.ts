import { resolveObjectURL } from 'node:buffer';

/*
 * What the fakes of the servers' pictures share (`covers.ts`, `postPictures.ts`). A picture is a
 * short text in them, since nothing in jsdom looks inside one.
 */

/** Answers a fake holds back: it awaits `released()` before each. */
export function holdable() {
  let held: Promise<void> | undefined;
  return {
    released: () => held,
    /** Holds every answer back until the returned function is called. */
    hold: (): (() => void) => {
      let release = () => {};
      held = new Promise((resolve) => {
        release = resolve;
      });
      return () => {
        held = undefined;
        release();
      };
    },
  };
}

/** The text of the picture an `img` shows; `'gone'` once its address is no longer good. */
export async function shownPicture({ src }: HTMLImageElement): Promise<string> {
  return (await resolveObjectURL(src)?.text()) ?? 'gone';
}
