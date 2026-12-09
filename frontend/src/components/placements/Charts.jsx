import { useState } from 'react';
import { Table2, BarChart3 } from 'lucide-react';

/*
 * Small chart kit for placement analytics. One hue (blue) for every mark: these charts compare
 * magnitudes, they never tell series apart, so no categorical palette is needed. Values and labels
 * use text colours; grid and axes stay light.
 */

const MARK = '#257de0';
const MARK_HOVER = '#1b64be';

/** Card with a title, an optional note, and a chart/table toggle when a table is given. */
export function ChartCard({ title, note, table, children, className = '' }) {
  const [showTable, setShowTable] = useState(false);
  return (
    <section className={`bg-white border border-gray-200 rounded-2xl p-4 md:p-5 ${className}`}>
      <div className="flex items-start justify-between gap-3 mb-4">
        <div>
          <h3 className="font-semibold text-gray-900">{title}</h3>
          {note && <p className="text-xs text-gray-500 mt-0.5">{note}</p>}
        </div>
        {table && (
          <button type="button" onClick={() => setShowTable((s) => !s)}
            className="inline-flex items-center gap-1.5 text-xs font-semibold text-gray-500 hover:text-gray-800 px-2 py-1 rounded-lg hover:bg-gray-100"
            aria-pressed={showTable}>
            {showTable ? <BarChart3 className="w-3.5 h-3.5" /> : <Table2 className="w-3.5 h-3.5" />}
            {showTable ? 'Chart' : 'Table'}
          </button>
        )}
      </div>
      {showTable && table ? <DataTable {...table} /> : children}
    </section>
  );
}

export function DataTable({ columns, rows }) {
  return (
    <div className="overflow-x-auto">
      <table className="w-full text-sm">
        <thead>
          <tr className="text-xs text-gray-500 border-b border-gray-100">
            {columns.map((c) => <th key={c.key} className={`py-2 px-2 font-semibold ${c.numeric ? 'text-right' : 'text-left'}`}>{c.label}</th>)}
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-50">
          {rows.map((r, i) => (
            <tr key={i}>
              {columns.map((c) => (
                <td key={c.key} className={`py-1.5 px-2 ${c.numeric ? 'text-right tabular-nums' : ''} text-gray-700`}>{r[c.key] ?? '—'}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

export function Empty({ children = 'No data for these filters yet.' }) {
  return <p className="text-sm text-gray-400 py-8 text-center">{children}</p>;
}

/**
 * Ranked horizontal bars on one baseline, value printed at the bar end. Rows: {label, value, sub?}.
 * Bars are capped at `max` (defaults to the largest value).
 */
export function HBars({ rows, max, format = (v) => v, emptyText }) {
  if (!rows?.length) return <Empty>{emptyText}</Empty>;
  const top = max ?? Math.max(...rows.map((r) => r.value), 0);
  return (
    <ul className="space-y-2.5">
      {rows.map((r) => (
        <li key={r.label} className="group" title={r.title || `${r.label}: ${format(r.value)}`}>
          <div className="flex items-baseline justify-between gap-3 text-sm mb-1">
            <span className="text-gray-800 truncate">{r.label}</span>
            <span className="text-gray-900 font-semibold tabular-nums shrink-0">
              {format(r.value)}{r.sub && <span className="text-gray-400 font-normal text-xs ml-1.5">{r.sub}</span>}
            </span>
          </div>
          <div className="h-2 rounded bg-gray-100">
            <div className="h-2 rounded transition-colors group-hover:bg-[#1b64be]"
              style={{ width: `${top > 0 ? Math.max((r.value / top) * 100, r.value > 0 ? 1.5 : 0) : 0}%`, background: MARK }} />
          </div>
        </li>
      ))}
    </ul>
  );
}

/**
 * Vertical columns for an ordered category axis (years, CTC bands, months), with a hover tooltip.
 * Rows: {label, value, tooltip?}. One axis only.
 */
export function Columns({ rows, format = (v) => v, height = 180, emptyText, labelEvery = 1 }) {
  const [hover, setHover] = useState(null);
  if (!rows?.length || rows.every((r) => !r.value)) return <Empty>{emptyText}</Empty>;
  const top = Math.max(...rows.map((r) => r.value), 0) || 1;
  const ticks = [0, 0.5, 1].map((t) => t * top);
  return (
    <div className="relative" onMouseLeave={() => setHover(null)}>
      <div className="flex gap-2">
        <div className="flex flex-col justify-between text-[10px] text-gray-400 tabular-nums text-right pr-1" style={{ height }}>
          {[...ticks].reverse().map((t) => <span key={t}>{format(Math.round(t * 10) / 10)}</span>)}
        </div>
        <div className="relative flex-1" style={{ height }}>
          {ticks.map((t) => (
            <div key={t} className="absolute left-0 right-0 border-t border-gray-100" style={{ bottom: `${(t / top) * 100}%` }} />
          ))}
          <div className="absolute inset-0 flex items-end gap-[2px]">
            {rows.map((r, i) => (
              <div key={r.label} className="flex-1 h-full flex items-end justify-center cursor-default"
                onMouseEnter={() => setHover(i)} onFocus={() => setHover(i)} tabIndex={0}
                aria-label={r.tooltip || `${r.label}: ${format(r.value)}`}>
                <div className="w-full max-w-10 rounded-t" style={{
                  height: `${(r.value / top) * 100}%`,
                  minHeight: r.value > 0 ? 2 : 0,
                  background: hover === i ? MARK_HOVER : MARK,
                }} />
              </div>
            ))}
          </div>
          {hover !== null && rows[hover] && (
            <div className="absolute z-10 -translate-x-1/2 -translate-y-full pointer-events-none bg-gray-900 text-white text-xs rounded-lg px-2.5 py-1.5 whitespace-pre shadow-lg"
              style={{ left: `${((hover + 0.5) / rows.length) * 100}%`, bottom: `${(rows[hover].value / top) * 100}%`, marginBottom: 6 }}>
              {rows[hover].tooltip || `${rows[hover].label}: ${format(rows[hover].value)}`}
            </div>
          )}
        </div>
      </div>
      <div className="flex gap-[2px] mt-1.5 pl-8">
        {rows.map((r, i) => (
          <span key={r.label} className="flex-1 text-center text-[10px] text-gray-500 truncate">
            {i % labelEvery === 0 ? r.label : ''}
          </span>
        ))}
      </div>
    </div>
  );
}

/** Headline number tile. */
export function StatTile({ label, value, sub, icon: Icon }) {
  return (
    <div className="bg-white border border-gray-200 rounded-2xl p-4">
      <p className="text-xs font-medium text-gray-500 flex items-center gap-1.5">{Icon && <Icon className="w-3.5 h-3.5" />}{label}</p>
      <p className="text-2xl font-bold text-gray-900 tabular-nums mt-1">{value ?? '—'}</p>
      {sub && <p className="text-xs text-gray-500 mt-0.5">{sub}</p>}
    </div>
  );
}
