interface Props {
  count: number;
}

/** A small count bubble; renders nothing for zero. */
export function Badge({ count }: Props) {
  if (count <= 0) return null;
  return <span className="badge">{count > 99 ? "99+" : count}</span>;
}
