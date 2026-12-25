import { useEffect, useState } from 'react';
import AdminQuestion from './AdminQuestion.jsx';

const endpoint = '/admin/games';
const newQuestion = () => ({
  id: crypto.randomUUID(), prompt: '', type: 'SINGLE_CORRECT', options: ['', ''], correctOption: null,
});
const newGame = () => ({ title: '', description: '', revision: null, questions: [newQuestion()] });

export default function AdminGames({ request, onSessionExpired }) {
  const [games, setGames] = useState(null);
  const [draft, setDraft] = useState(newGame);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [saved, setSaved] = useState(false);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    request(endpoint, { signal: controller.signal }).then(setGames).catch((failure) => {
      if (controller.signal.aborted) return;
      if (failure.status === 401) onSessionExpired(null);
      else setError(failure.message);
    });
    return () => controller.abort();
  }, [request, onSessionExpired, reload]);

  async function perform(action) {
    setBusy(true);
    setSaved(false);
    setError('');
    try {
      await action();
    } catch (failure) {
      if (failure.status === 401) onSessionExpired(null);
      else setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  function openGame(id) {
    perform(async () => setDraft(await request(endpoint + '/' + encodeURIComponent(id))));
  }

  function resetGame() {
    setDraft(newGame());
    setError('');
    setSaved(false);
  }

  function updateDraft(updates) {
    setDraft((current) => ({ ...current, ...updates }));
    setSaved(false);
  }

  function editQuestion(index, question) {
    updateDraft({ questions: draft.questions.map((current, position) => position === index ? question : current) });
  }

  function save(event) {
    event.preventDefault();
    perform(async () => {
      const path = draft.id ? endpoint + '/' + encodeURIComponent(draft.id) : endpoint;
      const { title, description, questions, revision } = draft;
      const stored = await request(path, {
        method: draft.id ? 'PUT' : 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ title, description, questions, revision }),
      });
      setDraft(stored);
      setGames((current) => [
        ...(current ?? []).filter(({ id }) => id !== stored.id), { id: stored.id, title: stored.title },
      ].sort((first, second) => first.title.localeCompare(second.title)));
      setSaved(true);
    });
  }

  return (
    <section aria-labelledby="admin-title">
      <h1 id="admin-title" className="page-title">Manage games</h1>
      {error && <p className="message" role="alert">{error}</p>}
      <div className="admin-layout">
        <aside className="admin-panel admin-library" aria-label="Games to edit">
          <button type="button" className="secondary-action" disabled={busy} onClick={resetGame}>New game</button>
          {games === null && (error
            ? <button type="button" className="text-button" onClick={() => { setError(''); setReload(reload + 1); }}>Retry list</button>
            : <p role="status">Loading games…</p>)}
          {games?.length > 0 && (
            <ul>
              {games.map((game) => (
                <li key={game.id}>
                  <button type="button" disabled={busy} aria-pressed={draft.id === game.id}
                    onClick={() => openGame(game.id)}>{game.title}</button>
                </li>
              ))}
            </ul>
          )}
        </aside>
        <form className="admin-panel admin-editor" onSubmit={save}>
          <h2>{draft.id ? 'Edit game' : 'Create game'}</h2>
          <fieldset className="admin-fields" disabled={busy}>
            <label>
              Game title
              <input required maxLength={120} value={draft.title}
                onChange={(event) => updateDraft({ title: event.target.value })} />
            </label>
            <label>
              Description
              <textarea required rows={3} maxLength={500} value={draft.description}
                onChange={(event) => updateDraft({ description: event.target.value })} />
            </label>
            <h3>Questions</h3>
            {draft.questions.map((question, index) => (
              <AdminQuestion key={question.id} question={question} number={index + 1}
                onChange={(value) => editQuestion(index, value)}
                onRemove={draft.questions.length > 1
                  ? () => updateDraft({ questions: draft.questions.filter((_, position) => position !== index) })
                  : undefined} />
            ))}
            <div className="admin-actions">
              <button type="button" className="secondary-action" disabled={draft.questions.length >= 50}
                onClick={() => updateDraft({ questions: [...draft.questions, newQuestion()] })}>Add question</button>
              <button type="submit" className="primary">Save game</button>
            </div>
          </fieldset>
          {busy && <p role="status">Working…</p>}
          {saved && <p role="status" className="correct">Game saved.</p>}
        </form>
      </div>
    </section>
  );
}
