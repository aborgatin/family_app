import { act } from '@testing-library/react';

/*
 * `IntersectionObserver` for tests: jsdom has none, and lays nothing out. Whatever is watched is near
 * the window at once, unless a test keeps it away (`setup.ts` installs it and starts each test so).
 */

let away = false;
const watching = new Set<FakeIntersectionObserver>();

class FakeIntersectionObserver {
  private readonly elements = new Set<Element>();

  constructor(private readonly callback: IntersectionObserverCallback) {}

  observe(element: Element) {
    this.elements.add(element);
    watching.add(this);
    if (!away) this.tell();
  }

  disconnect() {
    this.elements.clear();
    watching.delete(this);
  }

  tell() {
    const entries = [...this.elements].map((target) => ({ target, isIntersecting: true }));
    this.callback(
      entries as unknown as IntersectionObserverEntry[],
      this as unknown as IntersectionObserver,
    );
  }
}

/** Makes the fake the global `IntersectionObserver`, everything near again. */
export function installNearWindow() {
  away = false;
  watching.clear();
  globalThis.IntersectionObserver =
    FakeIntersectionObserver as unknown as typeof IntersectionObserver;
}

/** What is watched from now on is far from the window, until the returned function is called. */
export function keepAway(): () => void {
  away = true;
  return () => {
    away = false;
    act(() => {
      watching.forEach((observer) => {
        observer.tell();
      });
    });
  };
}
