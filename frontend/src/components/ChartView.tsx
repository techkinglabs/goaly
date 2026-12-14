import React, { useCallback, useMemo, useState } from 'react';
import { CartesianGrid, Legend, Line, LineChart, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import type { ChartDataPoint, ChartRange, Goal } from '../types';
import { windowScaledTarget } from '../utils/goalMath';
import { buildChartRows, buildChartSeries, windowTargetForGoal, type ChartSeries } from '../utils/chartSeries';
import { formatNumber, formatPercent } from '../utils/format';
import { usePersistedState } from '../hooks/usePersistedState';
import ChartCard from './ChartCard';
import EmptyState from './ui/EmptyState';
import Switch from './ui/Switch';

interface ChartViewProps {
    goals: Goal[];
    isDarkMode: boolean;
    data: ChartDataPoint[];
    range: ChartRange;
}

const SERIES_COLORS = [
    '#3b82f6',
    '#10b981',
    '#f59e0b',
    '#ef4444',
    '#8b5cf6',
    '#ec4899',
    '#14b8a6',
    '#f97316',
] as const;

const colorForIndex = (index: number): string => SERIES_COLORS[index % SERIES_COLORS.length];

const ChartView: React.FC<ChartViewProps> = ({ goals, isDarkMode, data, range: rangeKey }) => {
    const [showIdealPath, setShowIdealPath] = useState(true);
    const [showTargetLine, setShowTargetLine] = useState(true);
    // Opt-in overlays, off by default: the plain view is one cumulative
    // percent line per goal. Persisted like the goal sort mode.
    const [storedShowDaily, setStoredShowDaily] = usePersistedState<boolean>('goaly.charts.showDailyProgress', false);
    const [storedShowRaw, setStoredShowRaw] = usePersistedState<boolean>('goaly.charts.showRawValues', false);
    const showDailyProgress = storedShowDaily === true;
    const showRawValues = storedShowRaw === true;

    const goalNameMap = useMemo(() => {
        const map = new Map<number, string>();
        for (const goal of goals) map.set(goal.id, goal.name);
        return map;
    }, [goals]);

    const goalMap = useMemo(() => new Map(goals.map((goal) => [goal.id, goal])), [goals]);
    const allGoalIds = useMemo(() => goals.map((goal) => goal.id), [goals]);
    const goalIdsKey = useMemo(() => allGoalIds.join(','), [allGoalIds]);

    const [visibleGoals, setVisibleGoals] = useState<Set<number>>(() => new Set(allGoalIds));

    React.useEffect(() => {
        setVisibleGoals((previous) => {
            const next = new Set<number>();
            for (const id of allGoalIds) {
                if (previous.size === 0 || previous.has(id)) next.add(id);
            }
            if (next.size === previous.size && [...next].every((id) => previous.has(id))) {
                return previous;
            }
            return next;
        });
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [goalIdsKey]);

    const toggleGoal = useCallback((id: number) => {
        setVisibleGoals((previous) => {
            const next = new Set(previous);
            if (next.has(id)) next.delete(id);
            else next.add(id);
            return next;
        });
    }, []);

    const visibleGoalIds = useMemo(
        () => allGoalIds.filter((id) => visibleGoals.has(id)),
        [allGoalIds, visibleGoals]
    );

    const visibleGoalObjects = useMemo(
        () => visibleGoalIds.map((id) => goalMap.get(id)).filter((goal) => goal !== undefined),
        [visibleGoalIds, goalMap]
    );

    const chartData = useMemo(
        () => buildChartRows(data, visibleGoalIds),
        [data, visibleGoalIds]
    );

    const series = useMemo(
        () => buildChartSeries(visibleGoalObjects, { showDailyProgress, showRawValues, showIdealPath }),
        [visibleGoalObjects, showDailyProgress, showRawValues, showIdealPath]
    );

    const percentDomainMax = useMemo(() => {
        const max = data.reduce((currentMax, point) => {
            let dayMax = currentMax;
            for (const id of visibleGoalIds) {
                dayMax = Math.max(dayMax, point.totals[id] ?? 0, showDailyProgress ? (point.goals[id] ?? 0) : 0);
            }
            return dayMax;
        }, 0);
        return Math.max(100, Math.ceil(max / 25) * 25);
    }, [data, visibleGoalIds, showDailyProgress]);

    const percentTicks = useMemo(() => {
        const ticks = [0, 25, 50, 75, 100];
        for (let value = 125; value <= percentDomainMax; value += 25) ticks.push(value);
        return ticks;
    }, [percentDomainMax]);

    const rawDomainMax = useMemo(() => {
        const dataMax = data.reduce((currentMax, point) => {
            let rawMax = currentMax;
            for (const id of visibleGoalIds) {
                rawMax = Math.max(rawMax, point.cumulativeRaw[id] ?? 0);
            }
            return rawMax;
        }, 0);
        // Anchor at least to each visible goal's window target so the "Target"
        // reference line on the right axis is always visible (e.g. 60/week × 30d
        // = ~257, not just max(data) × 1.1 = ~145). The backend's constant
        // windowTargets denominator wins; windowScaledTarget is the fallback
        // for older payloads.
        const targetMax = visibleGoalIds.reduce(
            (max, id) => {
                const goal = goals.find((g) => g.id === id);
                if (!goal) return max;
                return Math.max(max, windowTargetForGoal(data, id, windowScaledTarget(goal, rangeKey)));
            },
            0,
        );
        const combined = Math.max(dataMax, targetMax);
        return combined > 0 ? Math.round(combined * 1.1) : 1;
    }, [data, visibleGoalIds, goals, rangeKey]);

    const goalTargets = useMemo(
        () =>
            visibleGoalIds.map((id) => {
                const goal = goals.find((g) => g.id === id);
                return {
                    id,
                    target: goal
                        ? windowTargetForGoal(data, id, windowScaledTarget(goal, rangeKey))
                        : 0,
                };
            }),
        [visibleGoalIds, goals, data, rangeKey],
    );

    const tooltipStyles = useMemo(
        () => ({
            contentStyle: {
                backgroundColor: isDarkMode ? '#1f2937' : '#ffffff',
                borderColor: isDarkMode ? '#374151' : '#e2e8f0',
            },
            itemStyle: { color: isDarkMode ? '#f9fafb' : '#0f172a' },
        }),
        [isDarkMode]
    );

    // Colour is stable per goal (position in the full list), so toggling a
    // goal off does not recolour the rest. Ideal paths are per goal, so
    // they take their goal's colour (dashed and faded) to stay attributable.
    const lineStroke = (entry: ChartSeries): string =>
        colorForIndex(Math.max(0, allGoalIds.indexOf(entry.goalId)));
    const lineDash = (entry: ChartSeries): string | undefined => {
        switch (entry.kind) {
            case 'daily': return '2 3';
            case 'raw': return '3 2';
            case 'ideal': return '8 4';
            default: return undefined;
        }
    };

    const gridClassName = isDarkMode ? 'dark:stroke-gray-700' : 'stroke-slate-200';
    const axisClassName = isDarkMode ? 'dark:fill-gray-300' : 'fill-slate-500';

    return (
        <div>
            {import.meta.env.DEV && (
                <div className="rounded bg-yellow-100 p-2 text-xs text-yellow-900">
                    Debug: goals={goals.length} ({goals.map(g => g.id).join(',')}), visibleGoalIds={visibleGoalIds.length}, chartData={chartData.length}, dataPoints={data.length}
                </div>
            )}
            <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
                <span className="form-label mb-0">Goals:</span>
                <div className="flex flex-wrap items-center gap-2">
                    {allGoalIds.map((id) => (
                        <label
                            key={id}
                            className="inline-flex cursor-pointer items-center gap-1 rounded border border-[var(--border)] px-2 py-1 text-sm surface"
                        >
                            <input
                                type="checkbox"
                                checked={visibleGoals.has(id)}
                                onChange={() => toggleGoal(id)}
                                className="accent-[var(--accent)]"
                            />
                            {goalNameMap.get(id) ?? `goal_${id}`}
                        </label>
                    ))}
                    {allGoalIds.length === 0 ? <span className="text-[var(--text-muted)]">No goals</span> : null}
                </div>
                <div className="flex flex-wrap items-center gap-3 rounded-full border border-[var(--border)] bg-[var(--bg-surface)] px-3 py-1.5 shadow-sm">
                    <Switch checked={showDailyProgress} onChange={() => setStoredShowDaily(p => !(p === true))} label="Daily" />
                    <div className="h-4 w-px bg-[var(--border)]" />
                    <Switch checked={showRawValues} onChange={() => setStoredShowRaw(p => !(p === true))} label="Raw values" />
                    <div className="h-4 w-px bg-[var(--border)]" />
                    <Switch checked={showIdealPath} onChange={() => setShowIdealPath(p => !p)} label="Ideal Path" />
                    <div className="h-4 w-px bg-[var(--border)]" />
                    <Switch checked={showTargetLine} onChange={() => setShowTargetLine(p => !p)} label="Target" />
                </div>
            </div>

            {chartData.length === 0 ? (
                <EmptyState
                    title="No progress data available"
                    description="Log a daily entry to start seeing your progress here."
                />
            ) : (
                <ChartCard title="Progress Over Time" fullscreenHeight="80vh">
                    <div className="h-full w-full">
                        <ResponsiveContainer width="100%" height="100%">
                            <LineChart data={chartData} margin={{ top: 20, right: showRawValues ? 55 : 20, left: 10, bottom: 35 }}>
                                <CartesianGrid strokeDasharray="3 3" className={gridClassName} opacity={0.3} />
                                <XAxis dataKey="entryDate" className={axisClassName} tick={{ fontSize: 11 }} interval="preserveStartEnd" />
                                <YAxis yAxisId="left" className={axisClassName} domain={[0, percentDomainMax]} ticks={percentTicks} tickFormatter={v => `${v}%`} width={50} />
                                {showRawValues && (
                                    <YAxis yAxisId="right" orientation="right" className={axisClassName} domain={[0, rawDomainMax]} tickFormatter={v => formatNumber(Number(v))} width={55} />
                                )}

                                {showTargetLine && (
                                    <ReferenceLine yAxisId="left" y={100} stroke={isDarkMode ? '#9ca3af' : '#94a3b8'} strokeDasharray="4 4" />
                                )}
                                {showTargetLine && showRawValues && goalTargets.map(({ id, target }) =>
                                    target > 0 ? (
                                        <ReferenceLine
                                            key={`target-raw-${id}`}
                                            yAxisId="right"
                                            y={target}
                                            stroke={isDarkMode ? '#9ca3af' : '#94a3b8'}
                                            strokeDasharray="4 4"
                                            label={{
                                                value: `Target (${Math.round(target)})`,
                                                position: 'insideTopRight',
                                                fill: isDarkMode ? '#9ca3af' : '#64748b',
                                                fontSize: 11,
                                            }}
                                        />
                                    ) : null,
                                )}

                                <Tooltip
                                    {...tooltipStyles}
                                    formatter={(value, name, item) => {
                                        const key = String(item?.dataKey ?? '');
                                        const entry = series.find((candidate) => candidate.key === key);
                                        if (!entry || entry.kind === 'ideal') {
                                            return [null as unknown as string, null as unknown as string];
                                        }
                                        const goal = goalMap.get(entry.goalId);
                                        const unit = goal?.unit ?? '';
                                        const payload = (item?.payload ?? {}) as Record<string, number>;
                                        if (entry.kind === 'raw') {
                                            return [`${formatNumber(Number(value))} ${unit}`, entry.name];
                                        }
                                        const rawValue = entry.kind === 'daily'
                                            ? payload[`dailyRaw_${entry.goalId}`]
                                            : payload[`cumRaw_${entry.goalId}`];
                                        const rawText = rawValue !== undefined ? ` (${formatNumber(rawValue)} ${unit})` : '';
                                        return [`${formatPercent(Number(value))}${rawText}`, entry.name];
                                    }}
                                />
                                <Legend wrapperStyle={{ paddingTop: 20 }} />

                                {series.map((entry) => (
                                    <Line
                                        key={entry.key}
                                        yAxisId={entry.yAxisId}
                                        type={entry.kind === 'ideal' ? 'linear' : 'monotone'}
                                        dataKey={entry.key}
                                        name={entry.name}
                                        legendType={entry.inLegend ? 'line' : 'none'}
                                        stroke={lineStroke(entry)}
                                        strokeWidth={entry.kind === 'cumulative' ? 2 : 1.5}
                                        strokeDasharray={lineDash(entry)}
                                        opacity={entry.kind === 'raw' ? 0.45 : entry.kind === 'ideal' ? 0.55 : entry.kind === 'daily' ? 0.8 : 1}
                                        dot={entry.kind === 'daily' ? { r: 2 } : false}
                                        activeDot={entry.kind === 'ideal' ? false : { r: 5 }}
                                        isAnimationActive={entry.kind !== 'ideal'}
                                    />
                                ))}
                            </LineChart>
                        </ResponsiveContainer>
                    </div>
                </ChartCard>
            )}
        </div>
    );
};

export default React.memo(ChartView);
