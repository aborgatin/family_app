import { useEffect, useState, type RefObject } from 'react';

/** Whether the element has come within a window's height of what is seen, once and for good. */
export function useNearWindow(element: RefObject<Element | null>): boolean {
  const [near, setNear] = useState(false);
  useEffect(() => {
    if (near || element.current === null) return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some(({ isIntersecting }) => isIntersecting)) setNear(true);
      },
      { rootMargin: '100% 0%' },
    );
    observer.observe(element.current);
    return () => {
      observer.disconnect();
    };
  }, [near, element]);
  return near;
}
