import React from 'react';
import { MoonIcon, SunIcon } from '../ui/icons';

interface AppHeaderProps {
  isDarkMode: boolean;
  onToggleDarkMode: () => void;
}

const AppHeader: React.FC<AppHeaderProps> = ({ isDarkMode, onToggleDarkMode }) => (
  <header className="header">
    <div className="container-app flex items-center justify-between">
      <h1 className="text-xl font-bold sm:text-2xl">Personal Progress Tracker</h1>
      <button
        type="button"
        onClick={onToggleDarkMode}
        className={`rounded-full p-2 transition-colors ${
          isDarkMode
            ? 'bg-slate-700/60 text-yellow-300 hover:bg-slate-600/70'
            : 'bg-slate-100 text-slate-700 hover:bg-slate-200'
        }`}
        aria-label={isDarkMode ? 'Switch to light mode' : 'Switch to dark mode'}
        aria-pressed={isDarkMode}
      >
        {isDarkMode ? <SunIcon /> : <MoonIcon />}
      </button>
    </div>
  </header>
);

export default React.memo(AppHeader);
