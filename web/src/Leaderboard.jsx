const numbers = new Intl.NumberFormat();

export default function Leaderboard({ rows, loading, unavailable, onRefresh }) {
  return (
    <section aria-labelledby="ranking-title">
      <div className="ranking-heading">
        <h1 id="ranking-title" className="page-title">Leaderboard</h1>
        <button type="button" className="secondary-action" disabled={loading} onClick={onRefresh}>
          Refresh
        </button>
      </div>
      {loading && <p role="status">Loading leaderboard…</p>}
      {!loading && !unavailable && rows.length === 0 && <p>No one has completed a game yet.</p>}
      {rows.length > 0 && (
        <div className="ranking-panel">
          <table aria-label="Top 100 players">
            <thead>
              <tr>
                <th scope="col">Rank</th>
                <th scope="col">Player</th>
                <th scope="col">Games</th>
                <th scope="col">Score</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.rank}>
                  <td className="ranking-position">{numbers.format(row.rank)}</td>
                  <th scope="row">{row.username}</th>
                  <td>{numbers.format(row.gamesCompleted)}</td>
                  <td className="ranking-score">{numbers.format(row.score)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
