import { KeyboardEvent, useState } from "react";
import { Airport } from "../api/worldApi";
import { AirportSearch, SEARCH_MIN_CHARS } from "../model/useAirportSearch";

interface Props {
  id: string;
  label: string;
  selected: Airport | null;
  onSelect: (airport: Airport | null) => void;
  search: AirportSearch;
  /** An airport that may not be chosen here (the other end of the route), with why. */
  exclude?: { iata: string; reason: string } | null;
  error?: string | null;
  disabled?: boolean;
}

const MAX_OPTIONS = 8;

export function airportLabel(a: Airport): string {
  return `${a.iata} · ${a.name}, ${a.city}`;
}

/**
 * An ARIA 1.2 combobox: type to search, ↑/↓ to move, Enter to pick, Esc to close. A picked airport
 * fills the input; typing again starts a new search. Gets everything as props, never fetches.
 */
export function AirportPicker({ id, label, selected, onSelect, search, exclude = null, error = null, disabled = false }: Props) {
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(-1);
  const listId = `${id}-listbox`;
  const hintId = `${id}-hint`;
  const errorId = `${id}-error`;

  const options = selected ? [] : search.airports.slice(0, MAX_OPTIONS);
  const isExcluded = (a: Airport) => exclude?.iata === a.iata;
  const searching = search.query.trim().length >= SEARCH_MIN_CHARS;
  const expanded = open && !selected && searching;
  const activeOption = expanded ? options[active] : undefined;

  function pick(airport: Airport) {
    if (isExcluded(airport)) return;
    onSelect(airport);
    search.setQuery("");
    setOpen(false);
    setActive(-1);
  }

  function type(value: string) {
    if (selected) onSelect(null);
    search.setQuery(value);
    setOpen(true);
    setActive(-1);
  }

  function move(step: 1 | -1) {
    if (options.length === 0) return;
    setOpen(true);
    setActive((i) => (i + step + options.length) % options.length);
  }

  function onKeyDown(e: KeyboardEvent<HTMLInputElement>) {
    if (e.key === "ArrowDown") {
      e.preventDefault();
      move(1);
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      move(-1);
    } else if (e.key === "Enter" && expanded) {
      e.preventDefault(); // pick, do not submit the form
      if (activeOption) pick(activeOption);
    } else if (e.key === "Escape" && expanded) {
      e.preventDefault();
      setOpen(false);
    }
  }

  let statusText: string | null = null;
  if (expanded && search.status === "loading" && options.length === 0) statusText = "Searching…";
  else if (expanded && search.status === "error") statusText = search.message ?? "Airport search failed.";
  else if (expanded && search.status === "ready" && options.length === 0) statusText = "No airport matches.";

  return (
    <div className="field airport-picker">
      <label htmlFor={id}>{label}</label>
      <div className="airport-picker__control">
        <input
          id={id}
          type="text"
          role="combobox"
          autoComplete="off"
          spellCheck={false}
          placeholder="City, airport or IATA code"
          value={selected ? airportLabel(selected) : search.query}
          onChange={(e) => type(e.target.value)}
          onFocus={() => setOpen(true)}
          onBlur={() => setOpen(false)}
          onKeyDown={onKeyDown}
          aria-autocomplete="list"
          aria-expanded={expanded}
          aria-controls={listId}
          aria-activedescendant={activeOption ? `${id}-option-${activeOption.iata}` : undefined}
          aria-invalid={error !== null}
          aria-describedby={`${hintId}${error ? ` ${errorId}` : ""}`}
          disabled={disabled}
        />
        {selected && (
          <button
            type="button"
            className="airport-picker__clear"
            aria-label={`Clear ${label}`}
            onClick={() => {
              onSelect(null);
              document.getElementById(id)?.focus();
            }}
            disabled={disabled}
          >
            ×
          </button>
        )}
        <ul id={listId} role="listbox" aria-label={`${label} airports`} className="airport-picker__list" hidden={!expanded || options.length === 0}>
          {options.map((a, i) => {
            const excluded = isExcluded(a);
            return (
              <li
                key={a.iata}
                id={`${id}-option-${a.iata}`}
                role="option"
                aria-selected={i === active}
                aria-disabled={excluded || undefined}
                className={`airport-option${i === active ? " airport-option--active" : ""}${excluded ? " airport-option--excluded" : ""}`}
                // Keep focus in the input so blur does not close the list before the click lands.
                onMouseDown={(e) => e.preventDefault()}
                onClick={() => pick(a)}
              >
                <span className="airport-option__iata">{a.iata}</span>
                <span className="airport-option__name">{a.name}</span>
                <span className="airport-option__city">
                  {a.city}, {a.countryCode}
                  {excluded && exclude ? ` · ${exclude.reason}` : ""}
                </span>
              </li>
            );
          })}
        </ul>
      </div>
      {statusText && <p className="airport-picker__status">{statusText}</p>}
      <p id={hintId} className="field__hint">
        {selected
          ? `${selected.name}, ${selected.city} (${selected.countryCode}). Type to choose another.`
          : `Type at least ${SEARCH_MIN_CHARS} letters, then pick from the list.`}
      </p>
      <p className="visually-hidden" aria-live="polite">
        {expanded && search.status === "ready" ? `${options.length} airport${options.length === 1 ? "" : "s"} found` : ""}
      </p>
      {error && (
        <p id={errorId} className="field__error" role="alert">
          {error}
        </p>
      )}
    </div>
  );
}
