import React from 'react';
import type { Tag } from '../../types';

interface TagChipProps {
  tag: Tag;
  /** Filled when selected (filter/picker), outlined otherwise. */
  selected?: boolean;
  onClick?: () => void;
}

/** Coloured tag label. Colour carries the meaning, chrome stays neutral. */
const TagChip: React.FC<TagChipProps> = ({ tag, selected = false, onClick }) => {
  const style: React.CSSProperties = selected
    ? { backgroundColor: tag.color, borderColor: tag.color, color: '#fff' }
    : { borderColor: tag.color, color: 'var(--text-secondary)' };
  const content = (
    <>
      <span
        aria-hidden="true"
        className="h-2 w-2 shrink-0 rounded-full"
        style={{ backgroundColor: selected ? '#fff' : tag.color }}
      />
      <span className="truncate">{tag.name}</span>
    </>
  );
  const className =
    'inline-flex max-w-full items-center gap-1.5 rounded-full border px-2 py-0.5 text-xs font-medium';
  if (!onClick) {
    return (
      <span className={className} style={style}>
        {content}
      </span>
    );
  }
  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={selected}
      className={`${className} transition-opacity hover:opacity-80`}
      style={style}
    >
      {content}
    </button>
  );
};

export default TagChip;
