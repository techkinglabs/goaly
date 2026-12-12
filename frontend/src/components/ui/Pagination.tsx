import React from 'react';

interface PaginationProps {
  page: number;
  pageSize: number;
  totalPages: number;
  totalElements: number;
  /** Rows actually shown on this page, for the "Showing x–y" label. */
  shownCount: number;
  onPageChange: (page: number) => void;
  /** When set, renders the per-page selector. */
  onPageSizeChange?: (size: number) => void;
}

/** Shared pagination footer for the entry tables. */
const Pagination: React.FC<PaginationProps> = ({
  page,
  pageSize,
  totalPages,
  totalElements,
  shownCount,
  onPageChange,
  onPageSizeChange,
}) => {
  if (totalElements === 0) return null;
  const shownFrom = shownCount === 0 ? 0 : page * pageSize + 1;
  const shownTo = page * pageSize + shownCount;
  return (
    <div className="mt-4 flex flex-wrap items-center gap-3 text-sm text-[var(--text-secondary)]">
      <span>
        Showing {shownFrom}–{shownTo} of {totalElements}
      </span>
      {onPageSizeChange ? (
        <label className="flex items-center gap-2">
          Per page
          <select
            className="form-input mb-0 w-auto"
            value={pageSize}
            onChange={(event) => onPageSizeChange(Number(event.target.value))}
            aria-label="Entries per page"
          >
            {[10, 20, 50].map((size) => (
              <option key={size} value={size}>
                {size}
              </option>
            ))}
          </select>
        </label>
      ) : null}
      <div className="ml-auto flex items-center gap-2">
        <button
          type="button"
          className="btn btn-secondary mb-0"
          disabled={page <= 0}
          onClick={() => onPageChange(page - 1)}
        >
          Previous
        </button>
        <span aria-live="polite">
          Page {page + 1} / {totalPages}
        </span>
        <button
          type="button"
          className="btn btn-secondary mb-0"
          disabled={page + 1 >= totalPages}
          onClick={() => onPageChange(page + 1)}
        >
          Next
        </button>
      </div>
    </div>
  );
};

export default Pagination;
