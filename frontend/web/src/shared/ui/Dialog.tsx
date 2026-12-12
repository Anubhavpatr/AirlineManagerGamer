import { KeyboardEvent, ReactNode, useEffect, useId, useRef } from "react";

interface Props {
  title: string;
  onClose: () => void;
  children: ReactNode;
  /** A wider panel, for the weekly calendar. */
  wide?: boolean;
}

const FOCUSABLE = 'button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])';

/**
 * A modal dialog: focus moves inside on open and back to the opener on close, Tab stays inside,
 * Esc and the backdrop close it. Built on a div (role="dialog") rather than <dialog>.showModal,
 * which jsdom does not implement.
 */
export function Dialog({ title, onClose, children, wide = false }: Props) {
  const titleId = useId();
  const panel = useRef<HTMLDivElement>(null);
  const body = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const opener = document.activeElement as HTMLElement | null;
    // The first control of the content, not the close button.
    const first = body.current?.querySelector<HTMLElement>(FOCUSABLE);
    (first ?? panel.current)?.focus();
    return () => opener?.focus?.();
  }, []);

  function onKeyDown(event: KeyboardEvent<HTMLDivElement>) {
    if (event.key === "Escape") {
      event.stopPropagation();
      onClose();
      return;
    }
    if (event.key !== "Tab" || !panel.current) return;
    const items = Array.from(panel.current.querySelectorAll<HTMLElement>(FOCUSABLE));
    if (items.length === 0) return;
    const first = items[0]!;
    const last = items[items.length - 1]!;
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  }

  return (
    <div className="fleet-dialog" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div ref={panel} className={`fleet-dialog__panel${wide ? " fleet-dialog__panel--wide" : ""}`} role="dialog" aria-modal="true" aria-labelledby={titleId} tabIndex={-1} onKeyDown={onKeyDown}>
        <div className="fleet-dialog__head">
          <h2 id={titleId} className="fleet-dialog__title">
            {title}
          </h2>
          <button type="button" className="fleet-dialog__close" aria-label="Close dialog" onClick={onClose}>
            ×
          </button>
        </div>
        <div ref={body} className="fleet-dialog__body">
          {children}
        </div>
      </div>
    </div>
  );
}
