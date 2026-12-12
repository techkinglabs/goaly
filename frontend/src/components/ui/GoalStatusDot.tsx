import React from 'react';

/**
 * Active = filled green dot, inactive = hollow gray ring. Shape differs
 * too, not only color, and inactive is neutral rather than an alarm.
 */
const GoalStatusDot: React.FC<{ active: boolean }> = ({ active }) => (
  <span
    className={`inline-block h-3 w-3 shrink-0 rounded-full ${
      active ? 'bg-green-500' : 'border-2 border-gray-400 bg-transparent'
    }`}
    title={active ? 'Active' : 'Inactive'}
    aria-label={active ? 'Active' : 'Inactive'}
    role="img"
  />
);

export default GoalStatusDot;
