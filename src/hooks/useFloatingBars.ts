import { useEffect, type RefObject } from "react";

/**
 * Show both navigation surfaces at rest, regardless of scroll position or
 * direction. Listen in capture phase for actual document and nested vertical
 * scrolling; horizontal carousels don't trigger it. State lives on the shell
 * DOM element so scrolling never causes a React feed re-render.
 */
const SCROLL_THRESHOLD_PX = 8;
const SETTLE_MS = 180;

export function useFloatingBars(rootRef: RefObject<HTMLDivElement>, enabled: boolean, routeKey: string) {
  useEffect(() => {
    const root = rootRef.current;
    if (!root || !enabled) return;

    const positions = new WeakMap<EventTarget, number>();
    positions.set(window, window.scrollY || document.documentElement.scrollTop || 0);
    let accumulated = 0;
    let lastMotion = -Infinity;
    let hidden = false;
    let timer: ReturnType<typeof setTimeout> | undefined;
    root.dataset.barsScrolling = "false";

    const reset = () => {
      if (timer) clearTimeout(timer);
      timer = undefined;
      accumulated = 0;
      lastMotion = -Infinity;
      if (hidden) {
        hidden = false;
        root.dataset.barsScrolling = "false";
      }
    };

    const editingOrFocused = () => {
      const element = document.activeElement;
      if (!(element instanceof HTMLElement)) return false;
      return element.matches("input:not([type=button]):not([type=checkbox]):not([type=radio]),textarea,[contenteditable=true]")
        || (element.matches(":focus-visible") && !!element.closest("[data-floating-bar]"));
    };
    const modalOpen = () => !!document.querySelector('[role="dialog"][data-state="open"],[aria-modal="true"],[data-radix-popper-content-wrapper][data-state="open"]');

    // Keep one idle timer rather than creating a new timeout for every
    // scroll event during a long fling.
    const settle = () => {
      const remaining = SETTLE_MS - (performance.now() - lastMotion);
      if (remaining > 0) timer = setTimeout(settle, remaining);
      else reset();
    };

    const onScroll = (event: Event) => {
      const target = event.target;
      let key: EventTarget;
      let y: number;
      if (target === document || target === window || target === document.documentElement || target === document.body) {
        key = window;
        y = window.scrollY || document.documentElement.scrollTop || 0;
      } else if (target instanceof HTMLElement && root.contains(target) && target.scrollHeight > target.clientHeight + 1) {
        key = target;
        y = target.scrollTop;
      } else {
        return;
      }
      // Scroll events also fire on horizontal story/media carousels; only
      // changes to vertical position count.
      const previous = positions.get(key) ?? 0;
      positions.set(key, y);
      const distance = Math.abs(y - previous);
      if (distance < .25) return;

      const now = performance.now();
      if (now - lastMotion > SETTLE_MS) accumulated = 0;
      lastMotion = now;
      accumulated += distance;
      if (!hidden && accumulated < SCROLL_THRESHOLD_PX) return;

      if (!hidden) {
        if (editingOrFocused() || modalOpen()) {
          reset();
          return;
        }
        hidden = true;
        root.dataset.barsScrolling = "true";
        timer = setTimeout(settle, SETTLE_MS);
      }
    };

    const onFocus = (event: FocusEvent) => {
      if (event.target instanceof HTMLElement && (event.target.closest('[data-floating-bar],[role="dialog"],[aria-modal="true"]')
        || event.target.matches("input,textarea,[contenteditable=true]"))) reset();
    };
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Tab" || event.key === "Escape") reset();
    };

    window.addEventListener("scroll", onScroll, { passive: true, capture: true });
    window.addEventListener("resize", reset, { passive: true });
    window.addEventListener("focus", reset);
    document.addEventListener("visibilitychange", reset);
    document.addEventListener("focusin", onFocus);
    document.addEventListener("keydown", onKey);
    return () => {
      reset();
      delete root.dataset.barsScrolling;
      window.removeEventListener("scroll", onScroll, true);
      window.removeEventListener("resize", reset);
      window.removeEventListener("focus", reset);
      document.removeEventListener("visibilitychange", reset);
      document.removeEventListener("focusin", onFocus);
      document.removeEventListener("keydown", onKey);
    };
  }, [rootRef, enabled, routeKey]);
}
