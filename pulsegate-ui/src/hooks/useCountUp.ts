import { useEffect, useRef, useState } from 'react';

const DURATION_MS = 700;

function prefersReducedMotion(): boolean {
  return typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}

/**
 * Animates from zero to the target the first time a value arrives; later
 * updates (from polling) snap to the new value, because a number that keeps
 * re-counting on every refresh reads as instability.
 */
export function useCountUp(target: number | null | undefined): number | null {
  const [value, setValue] = useState<number | null>(null);
  const animated = useRef(false);

  useEffect(() => {
    if (target === null || target === undefined) {
      return;
    }
    if (animated.current || prefersReducedMotion()) {
      setValue(target);
      return;
    }
    animated.current = true;
    let frame = 0;
    const start = performance.now();
    const step = (now: number) => {
      const progress = Math.min(1, (now - start) / DURATION_MS);
      const eased = 1 - Math.pow(1 - progress, 3);
      setValue(target * eased);
      if (progress < 1) {
        frame = requestAnimationFrame(step);
      }
    };
    frame = requestAnimationFrame(step);
    return () => cancelAnimationFrame(frame);
  }, [target]);

  return value;
}
