import React from 'react';
import {
  ResponsiveContainer,
  BarChart, Bar,
  LineChart, Line,
  AreaChart, Area,
  PieChart, Pie, Cell,
  XAxis, YAxis, CartesianGrid, Tooltip, Legend,
} from 'recharts';

export interface ChartSpec {
  type: 'bar' | 'line' | 'area' | 'pie' | 'donut';
  title: string;
  xKey: string;
  series: { key: string; name: string; color: string }[];
  data: Record<string, any>[];
}

const PIE_COLORS = ['#0F766E', '#0284C7', '#D97706', '#059669', '#E11D48', '#475569', '#0D9488', '#0369A1'];

const TYPE_LABELS: Record<string, string> = {
  bar: 'Bar Chart',
  line: 'Line Chart',
  area: 'Area Chart',
  pie: 'Pie Chart',
  donut: 'Donut Chart',
};

export const DynamicChart: React.FC<{ spec: ChartSpec; height?: number }> = ({ spec, height = 285 }) => {
  if (!spec || !spec.data || spec.data.length === 0) {
    return <div className="py-8 text-center text-sm text-slate-400">No data available for the selected time range.</div>;
  }

  const maxLabelLen = Math.max(...spec.data.map((d) => String(d[spec.xKey] ?? '').length), 0);
  const useHorizontalBar = spec.type === 'bar' && (spec.data.length > 5 || maxLabelLen > 14);
  const computedHeight = useHorizontalBar ? Math.max(height, spec.data.length * 32 + 56) : height;

  return (
    <div className="mt-3 rounded-xl border border-slate-200 bg-slate-50/40 p-4">
      <div className="mb-3 flex items-center justify-between gap-2">
        <h4 className="text-sm font-semibold text-slate-800">{spec.title}</h4>
        <span className="rounded-md bg-white px-2 py-0.5 text-[11px] font-medium text-slate-500 border border-slate-200">
          {TYPE_LABELS[spec.type] || spec.type}
        </span>
      </div>
      <div style={{ width: '100%', height: computedHeight }}>
        <ResponsiveContainer>
          {spec.type === 'line' ? (
            <LineChart data={spec.data} margin={{ top: 8, right: 16, left: 0, bottom: 4 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" />
              <XAxis dataKey={spec.xKey} tick={{ fontSize: 11, fill: '#64748B' }} tickFormatter={(v) => String(v).length === 10 ? String(v).slice(5) : String(v)} />
              <YAxis tick={{ fontSize: 11, fill: '#64748B' }} allowDecimals={false} />
              <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
              <Legend wrapperStyle={{ fontSize: 12 }} />
              {spec.series.map((s) => (
                <Line key={s.key} type="monotone" dataKey={s.key} name={s.name} stroke={s.color} strokeWidth={2.5} dot={{ r: 3 }} activeDot={{ r: 5 }} />
              ))}
            </LineChart>
          ) : spec.type === 'area' ? (
            <AreaChart data={spec.data} margin={{ top: 8, right: 16, left: 0, bottom: 4 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" />
              <XAxis dataKey={spec.xKey} tick={{ fontSize: 11, fill: '#64748B' }} />
              <YAxis tick={{ fontSize: 11, fill: '#64748B' }} allowDecimals={false} />
              <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
              <Legend wrapperStyle={{ fontSize: 12 }} />
              {spec.series.map((s) => (
                <Area key={s.key} type="monotone" dataKey={s.key} name={s.name} stroke={s.color} fill={s.color} fillOpacity={0.14} strokeWidth={2} />
              ))}
            </AreaChart>
          ) : spec.type === 'pie' || spec.type === 'donut' ? (
            <PieChart>
              <Pie
                data={spec.data}
                dataKey={spec.series[0]?.key || 'value'}
                nameKey={spec.xKey}
                cx="50%"
                cy="48%"
                innerRadius={spec.type === 'donut' ? 56 : 0}
                outerRadius={92}
                paddingAngle={2}
                label={({ name, percent }) => `${name} (${(percent * 100).toFixed(0)}%)`}
                labelLine={{ stroke: '#CBD5E1' }}
              >
                {spec.data.map((_, i) => (
                  <Cell key={i} fill={PIE_COLORS[i % PIE_COLORS.length]} />
                ))}
              </Pie>
              <Tooltip
                contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }}
                formatter={(val: any, name: any) => [`${Number(val).toLocaleString()}`, name]}
              />
              <Legend wrapperStyle={{ fontSize: 12 }} />
            </PieChart>
          ) : useHorizontalBar ? (
            <BarChart data={spec.data} layout="vertical" margin={{ top: 4, right: 20, left: 8, bottom: 4 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" horizontal={false} />
              <XAxis type="number" tick={{ fontSize: 11, fill: '#64748B' }} allowDecimals={false} />
              <YAxis type="category" dataKey={spec.xKey} width={155} tick={{ fontSize: 11, fill: '#334155' }} />
              <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
              <Legend wrapperStyle={{ fontSize: 12 }} />
              {spec.series.map((s) => (
                <Bar key={s.key} dataKey={s.key} name={s.name} fill={s.color} radius={[0, 4, 4, 0]} stackId={spec.series.length > 1 ? 'a' : undefined} />
              ))}
            </BarChart>
          ) : (
            <BarChart data={spec.data} margin={{ top: 8, right: 16, left: 0, bottom: 4 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" vertical={false} />
              <XAxis dataKey={spec.xKey} tick={{ fontSize: 11, fill: '#64748B' }} />
              <YAxis tick={{ fontSize: 11, fill: '#64748B' }} allowDecimals={false} />
              <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
              <Legend wrapperStyle={{ fontSize: 12 }} />
              {spec.series.map((s) => (
                <Bar key={s.key} dataKey={s.key} name={s.name} fill={s.color} radius={[5, 5, 0, 0]} />
              ))}
            </BarChart>
          )}
        </ResponsiveContainer>
      </div>
    </div>
  );
};
