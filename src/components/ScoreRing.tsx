export default function ScoreRing({ value, size = 92 }: { value: number; size?: number }) {
  const r = 36
  const c = 2 * Math.PI * r
  const offset = c - (value / 100) * c
  return (
    <svg width={size} height={size} viewBox="0 0 88 88" role="img" aria-label={`Overall fit ${value} out of 100`}>
      <circle cx="44" cy="44" r={r} fill="none" stroke="rgba(238, 246, 250, 0.16)" strokeWidth="6" />
      <circle
        cx="44"
        cy="44"
        r={r}
        fill="none"
        stroke="#33b6d6"
        strokeWidth="6"
        strokeDasharray={c}
        strokeDashoffset={offset}
        strokeLinecap="round"
        transform="rotate(-90 44 44)"
      />
      <text
        x="44"
        y="50"
        textAnchor="middle"
        fill="#eef6fa"
        fontFamily="'IBM Plex Mono', ui-monospace, monospace"
        fontSize="21"
        fontWeight="500"
      >
        {value}
      </text>
    </svg>
  )
}
