import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { ArrowDown, ArrowUp, Pencil, Trash2 } from 'lucide-react';
import type { DailyEntry, EntrySortField, Goal } from '../types';
import { useEntryPage } from '../hooks/useEntryPage';
import { formatDate } from '../utils/date';
import { formatNumber, formatPercent } from '../utils/format';
import EmptyState from './ui/EmptyState';
import Pagination from './ui/Pagination';
import { getErrorMessage } from '../lib/http';

interface DailyEntryListProps {
  goals: Goal[];
  onEdit?: (entry: DailyEntry) => void;
  onDelete?: (id: number) => void;
  deletingEntryId?: number | null;
}

type SortKey = EntrySortField;

interface EntryRowProps {
  entry: DailyEntry;
  goalName: string;
  progress: number;
  isDeleting: boolean;
  onEdit?: (entry: DailyEntry) => void;
  onDelete?: (id: number) => void;
}

const EntryRow = React.memo<EntryRowProps>(
  ({ entry, goalName, progress, isDeleting, onEdit, onDelete }) => {
    const handleEdit = useCallback(() => onEdit?.(entry), [onEdit, entry]);
    const handleDelete = useCallback(() => onDelete?.(entry.id), [onDelete, entry.id]);

    return (
      <tr className={isDeleting ? 'opacity-50' : undefined}>
        <td>
          <span className="whitespace-nowrap">{goalName}</span>
          {entry.generated ? (
            <span className="badge badge-info ml-2" title="Generated from a source entry. Edit the source entry to change or delete this.">Calculated</span>
          ) : null}
          {entry.note ? (
            <div className="text-xs text-[var(--text-muted)]">{entry.note}</div>
          ) : null}
        </td>
        <td className="whitespace-nowrap">{formatDate(entry.entryDate)}</td>
        <td className="whitespace-nowrap">{formatNumber(entry.actualValue)}</td>
        <td className="whitespace-nowrap">{entry.targetValue == null ? '—' : formatNumber(entry.targetValue)}</td>
        <td className="whitespace-nowrap">
          <div className="flex items-center">
            <div
              className="progress-track mr-2 h-2.5 w-24"
              role="progressbar"
              aria-valuenow={Math.round(progress)}
              aria-valuemin={0}
              aria-valuemax={100}
            >
              <div
                className="h-2.5 rounded-full bg-blue-600"
                style={{ width: `${Math.min(progress, 100)}%` }}
              />
            </div>
            <span>{formatPercent(progress, 0)}</span>
          </div>
        </td>
        <td className="whitespace-nowrap text-sm font-medium">
          {entry.generated ? null : onEdit ? (
            <button
              type="button"
              onClick={handleEdit}
              aria-label={`Edit entry for ${goalName}`}
              title="Edit"
              className="btn-icon mr-3 text-indigo-600 hover:text-indigo-900 dark:text-indigo-400 dark:hover:text-indigo-300"
            >
              <Pencil size={18} />
            </button>
          ) : null}
          {entry.generated ? null : onDelete ? (
            <button
              type="button"
              onClick={handleDelete}
              disabled={isDeleting}
              aria-label={`Delete entry for ${goalName}`}
              title="Delete"
              className="btn-icon text-red-600 hover:text-red-900 dark:text-red-400 dark:hover:text-red-300"
            >
              <Trash2 size={18} />
            </button>
          ) : null}
        </td>
      </tr>
    );
  }
);

EntryRow.displayName = 'EntryRow';

const DailyEntryList: React.FC<DailyEntryListProps> = ({
  goals,
  onEdit,
  onDelete,
  deletingEntryId = null,
}) => {
  const [sortKey, setSortKey] = useState<SortKey>('entryDate');
  const [sortAsc, setSortAsc] = useState(false);
  const [goalFilter, setGoalFilter] = useState<number | null>(null);
  const [dateFrom, setDateFrom] = useState('');
  const [dateTo, setDateTo] = useState('');
  const [page, setPage] = useState(0);
  const [pageSize, setPageSize] = useState(20);

  const goalNameMap = useMemo(() => {
    const map = new Map<number, string>();
    for (const goal of goals) map.set(goal.id, goal.name);
    return map;
  }, [goals]);

  const getGoalName = useCallback(
    (goalId: number) => goalNameMap.get(goalId) ?? 'Unknown Goal',
    [goalNameMap]
  );

  // Only the visible page is fetched; filters, sorting and paging run
  // in the database (GET /api/entries?page&size&goalId&dateFrom&dateTo).
  const pageQuery = useEntryPage({
    goalId: goalFilter ?? undefined,
    dateFrom: dateFrom || undefined,
    dateTo: dateTo || undefined,
    page,
    size: pageSize,
    sortField: sortKey,
    sortDirection: sortAsc ? 'asc' : 'desc',
  });
  const currentPage = pageQuery.data;
  const pageItems = currentPage?.content ?? [];
  const totalElements = currentPage?.totalElements ?? 0;
  const totalPages = currentPage?.totalPages ?? 1;
  // Deleting the last row of the last page shrinks totalPages below the
  // current page; step back instead of showing an empty page.
  useEffect(() => {
    if (currentPage && totalPages > 0 && page >= totalPages) {
      setPage(totalPages - 1);
    }
  }, [currentPage, page, totalPages]);

  const toggleSort = useCallback(
    (key: SortKey) => {
      // Updater functions must stay pure, so branch on current state here
      // rather than nesting a setState inside another updater.
      setPage(0);
      if (sortKey === key) {
        setSortAsc((previous) => !previous);
      } else {
        setSortKey(key);
        setSortAsc(true);
      }
    },
    [sortKey]
  );

  const hasFilters = goalFilter != null || Boolean(dateFrom) || Boolean(dateTo);

  const clearFilters = useCallback(() => {
    setGoalFilter(null);
    setDateFrom('');
    setDateTo('');
    setPage(0);
  }, []);


  const columns: Array<{ key: SortKey | null; label: string }> = [
    { key: null, label: 'Goal' },
    { key: 'entryDate', label: 'Date' },
    { key: 'actualValue', label: 'Actual' },
    { key: 'targetValue', label: 'Target' },
    { key: null, label: 'Progress' },
  ];

  return (
    <div>
      <div className="mb-4 flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <select
          className="form-input mb-0 sm:w-auto"
          style={{ width: 'auto', flex: '1 1 12rem' }}
          value={goalFilter ?? ''}
          onChange={(event) => { setGoalFilter(event.target.value ? Number(event.target.value) : null); setPage(0); }}
          aria-label="Filter by goal"
        >
          <option value="">All Goals</option>
          {goals.map((goal) => (
            <option key={goal.id} value={goal.id}>
              {goal.name}
            </option>
          ))}
        </select>
        <label className="flex items-center gap-2 text-sm">
          <span>From</span>
          <input
            type="date"
            className="form-input mb-0"
            style={{ width: 'auto', flex: '1 1 auto' }}
            value={dateFrom}
            onChange={(event) => { setDateFrom(event.target.value); setPage(0); }}
            aria-label="From date"
          />
        </label>
        <label className="flex items-center gap-2 text-sm">
          <span>To</span>
          <input
            type="date"
            className="form-input mb-0"
            style={{ width: 'auto', flex: '1 1 auto' }}
            value={dateTo}
            onChange={(event) => { setDateTo(event.target.value); setPage(0); }}
            aria-label="To date"
          />
        </label>
        {hasFilters ? (
          <button type="button" className="btn btn-secondary mb-0" onClick={clearFilters}>
            Clear
          </button>
        ) : null}
      </div>

      <div className="table-wrap">
        <table className="table">
          <thead>
            <tr>
              {columns.map(({ key, label }) => (
                <th key={label} scope="col" aria-sort={key != null && sortKey === key ? (sortAsc ? 'ascending' : 'descending') : 'none'}>
                  {key != null ? (
                    <button
                      type="button"
                      className="flex items-center font-semibold"
                      onClick={() => toggleSort(key)}
                    >
                      {label}
                      {sortKey === key ? (
                        sortAsc ? (
                          <ArrowUp size={14} className="ml-1 inline" />
                        ) : (
                          <ArrowDown size={14} className="ml-1 inline" />
                        )
                      ) : null}
                    </button>
                  ) : (
                    label
                  )}
                </th>
              ))}
              <th scope="col">Actions</th>
            </tr>
          </thead>

          <tbody>
            {pageItems.map((entry) => (
              <EntryRow
                key={entry.id}
                entry={entry}
                goalName={getGoalName(entry.goalId)}
                progress={entry.targetValue != null && entry.targetValue > 0 ? (entry.actualValue / entry.targetValue) * 100 : 0}
                isDeleting={deletingEntryId === entry.id}
                onEdit={onEdit}
                onDelete={onDelete}
              />
            ))}
          </tbody>
        </table>

        {pageQuery.isError ? (
          <EmptyState
            title="Could not load entries"
            description={getErrorMessage(pageQuery.error)}
            action={
              <button type="button" className="btn btn-secondary" onClick={() => void pageQuery.refetch()}>
                Retry
              </button>
            }
          />
        ) : !pageQuery.isLoading && totalElements === 0 ? (
          <EmptyState
            title={hasFilters ? 'No entries match your filters' : 'No daily entries yet'}
            description={
              hasFilters
                ? 'Try clearing the filters to see all entries.'
                : 'Add your first entry to start tracking progress.'
            }
            action={
              hasFilters ? (
                <button type="button" className="btn btn-secondary" onClick={clearFilters}>
                  Clear filters
                </button>
              ) : undefined
            }
          />
        ) : null}
      </div>

      <Pagination
        page={page}
        pageSize={pageSize}
        totalPages={totalPages}
        totalElements={totalElements}
        shownCount={pageItems.length}
        onPageChange={setPage}
        onPageSizeChange={(size) => { setPageSize(size); setPage(0); }}
      />
    </div>
  );
};

export default React.memo(DailyEntryList);
