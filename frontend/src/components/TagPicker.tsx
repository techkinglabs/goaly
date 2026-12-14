import React, { useCallback, useState } from 'react';
import { useTags } from '../hooks/useTags';
import { useAsyncAction } from '../hooks/useAsyncAction';
import { useConfirm } from './ui/ConfirmProvider';
import TagChip from './ui/TagChip';
import { TAG_COLORS, toggleTagSelection } from '../utils/tags';
import type { Tag } from '../types';

interface TagPickerProps {
  selectedTagIds: number[];
  onChange: (tagIds: number[]) => void;
}

/**
 * Tag selection for the goal form: toggle existing tags, create a new
 * one inline (name + preset colour), and a manage mode for renaming,
 * recolouring and deleting tags. Deleting a tag removes it from every
 * goal; goals themselves are untouched.
 */
const TagPicker: React.FC<TagPickerProps> = ({ selectedTagIds, onChange }) => {
  const { tags, createTag, updateTag, deleteTag, isMutating } = useTags();
  const runAction = useAsyncAction();
  const confirm = useConfirm();

  const [newName, setNewName] = useState('');
  const [newColor, setNewColor] = useState<string>(TAG_COLORS[0]);
  const [managing, setManaging] = useState(false);
  const [renameDrafts, setRenameDrafts] = useState<Record<number, string>>({});

  const handleCreate = useCallback(async () => {
    const name = newName.trim();
    if (!name) return;
    const created = await runAction(() => createTag({ name, color: newColor }), {
      errorMessage: 'Failed to create tag',
    });
    if (created) {
      onChange([...selectedTagIds, created.id]);
      setNewName('');
    }
  }, [newName, newColor, createTag, runAction, onChange, selectedTagIds]);

  const handleRename = useCallback(
    async (tag: Tag) => {
      const name = (renameDrafts[tag.id] ?? tag.name).trim();
      if (!name || name === tag.name) return;
      await runAction(() => updateTag({ id: tag.id, payload: { name, color: tag.color } }), {
        errorMessage: 'Failed to rename tag',
      });
    },
    [renameDrafts, updateTag, runAction]
  );

  const handleRecolor = useCallback(
    async (tag: Tag, color: string) => {
      if (color === tag.color) return;
      await runAction(
        () => updateTag({ id: tag.id, payload: { name: tag.name, color } }),
        { errorMessage: 'Failed to recolour tag' }
      );
    },
    [updateTag, runAction]
  );

  const handleDelete = useCallback(
    async (tag: Tag) => {
      const ok = await confirm({
        title: 'Delete tag',
        message: `Delete tag "${tag.name}"? It will be removed from every goal. Goals are not deleted.`,
        confirmLabel: 'Delete',
        destructive: true,
      });
      if (!ok) return;
      const deleted = await runAction(() => deleteTag(tag.id), {
        errorMessage: 'Failed to delete tag',
      });
      if (deleted !== undefined) {
        onChange(selectedTagIds.filter((id) => id !== tag.id));
      }
    },
    [confirm, deleteTag, runAction, onChange, selectedTagIds]
  );

  return (
    <div>
      <div className="flex flex-wrap items-center gap-1.5">
        {tags.map((tag) => (
          <TagChip
            key={tag.id}
            tag={tag}
            selected={selectedTagIds.includes(tag.id)}
            onClick={() => onChange(toggleTagSelection(selectedTagIds, tag.id))}
          />
        ))}
        {tags.length === 0 ? (
          <span className="text-xs text-[var(--text-muted)]">No tags yet. Create the first one below.</span>
        ) : null}
        {tags.length > 0 ? (
          <button
            type="button"
            onClick={() => setManaging((value) => !value)}
            className="ml-auto text-xs font-medium text-[var(--accent)] hover:underline"
            aria-expanded={managing}
          >
            {managing ? 'Done managing' : 'Manage tags'}
          </button>
        ) : null}
      </div>

      {managing ? (
        <ul className="mt-3 space-y-2">
          {tags.map((tag) => (
            <li key={tag.id} className="flex flex-wrap items-center gap-2">
              <input
                type="text"
                value={renameDrafts[tag.id] ?? tag.name}
                onChange={(event) =>
                  setRenameDrafts((previous) => ({ ...previous, [tag.id]: event.target.value }))
                }
                onBlur={() => void handleRename(tag)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter') {
                    event.preventDefault();
                    void handleRename(tag);
                  }
                }}
                className="form-input w-36"
                aria-label={`Rename tag ${tag.name}`}
                maxLength={50}
              />
              <span className="flex gap-1" role="group" aria-label={`Colour for ${tag.name}`}>
                {TAG_COLORS.map((color) => (
                  <button
                    key={color}
                    type="button"
                    onClick={() => void handleRecolor(tag, color)}
                    aria-label={`Set ${tag.name} colour to ${color}`}
                    aria-pressed={tag.color === color}
                    className={`h-5 w-5 rounded-full ${tag.color === color ? 'ring-2 ring-[var(--text-primary)] ring-offset-1' : ''}`}
                    style={{ backgroundColor: color }}
                  />
                ))}
              </span>
              <button
                type="button"
                onClick={() => void handleDelete(tag)}
                disabled={isMutating}
                className="text-xs font-medium text-red-600 hover:underline dark:text-red-400"
              >
                Delete
              </button>
            </li>
          ))}
        </ul>
      ) : null}

      <div className="mt-3 flex flex-wrap items-center gap-2">
        <input
          type="text"
          value={newName}
          onChange={(event) => setNewName(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter') {
              event.preventDefault();
              void handleCreate();
            }
          }}
          placeholder="New tag, e.g. Health"
          className="form-input w-44"
          aria-label="New tag name"
          maxLength={50}
        />
        <span className="flex gap-1" role="group" aria-label="New tag colour">
          {TAG_COLORS.map((color) => (
            <button
              key={color}
              type="button"
              onClick={() => setNewColor(color)}
              aria-label={`New tag colour ${color}`}
              aria-pressed={newColor === color}
              className={`h-5 w-5 rounded-full ${newColor === color ? 'ring-2 ring-[var(--text-primary)] ring-offset-1' : ''}`}
              style={{ backgroundColor: color }}
            />
          ))}
        </span>
        <button
          type="button"
          onClick={() => void handleCreate()}
          disabled={!newName.trim() || isMutating}
          className="btn btn-secondary"
        >
          Add tag
        </button>
      </div>
    </div>
  );
};

export default TagPicker;
