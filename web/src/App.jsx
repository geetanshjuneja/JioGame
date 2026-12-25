import React, { useEffect, useState } from 'react';
import AdminGames from './AdminGames.jsx';
import AuthPage from './AuthPage.jsx';
import Leaderboard from './Leaderboard.jsx';
import Pagination from './Pagination.jsx';
import QuestionInput from './QuestionInput.jsx';

async function api(path, options) {
  const response = await fetch('/api' + path, { cache: 'no-store', ...options });
  if (!response.ok) {
    const body = await response.json().catch(() => ({}));
    const error = new Error(body.message || 'That did not work. Please try again.');
    error.status = response.status;
    throw error;
  }
  return response.status === 204 ? null : response.json();
}

function json(body) {
  return {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  };
}

function submittedAnswer(question, selection) {
  switch (question.type) {
    case 'MULTI_CORRECT':
      return selection?.length ? { selectedOptions: selection } : null;
    case 'EQUALITY_MATCH':
      return selection?.trim() ? { value: selection.trim() } : null;
    default:
      return Number.isInteger(selection) ? { selectedOption: selection } : null;
  }
}

function currentRoute() {
  return window.location.hash;
}

function pageQuery(page) {
  return page === 0 ? '' : '?page=' + page;
}

function catalogUrl(page) {
  return '#/games' + pageQuery(page);
}

export function App() {
  const [session, setSession] = useState(undefined);
  const [route, setRoute] = useState(currentRoute);
  const [path, search] = route.split('?');
  const showLeaderboard = path === '#/leaderboard';
  const showAdmin = path === '#/admin';
  const attemptId = /^#\/play\/([a-f0-9-]+)$/.exec(path)?.[1] ?? null;
  const requestedPage = Number(new URLSearchParams(search).get('page'));
  const maxPage = showLeaderboard ? Number.MAX_SAFE_INTEGER - 1 : 2147483647;
  const page = Number.isInteger(requestedPage) && requestedPage >= 0 && requestedPage <= maxPage
    ? requestedPage : 0;
  const authPage = path === '#/register' || (path !== '#/login' && session?.registered === false)
    ? 'register' : 'login';
  const [gamePage, setGamePage] = useState(null);
  const currentGamePage = gamePage?.page === page ? gamePage : null;
  const [attempt, setAttempt] = useState(null);
  const [rankingPage, setRankingPage] = useState(null);
  const currentRankingPage = rankingPage?.page === page ? rankingPage : null;
  const [selection, setSelection] = useState(null);
  const [feedback, setFeedback] = useState(null);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [reload, setReload] = useState(0);
  const [rankingReload, setRankingReload] = useState(0);

  useEffect(() => {
    const onHashChange = () => {
      setError('');
      setRoute(currentRoute());
    };
    window.addEventListener('hashchange', onHashChange);
    return () => window.removeEventListener('hashchange', onHashChange);
  }, []);

  useEffect(() => {
    let cancelled = false;
    api('/session').then((player) => {
      if (!cancelled) setSession(player);
    }).catch((failure) => {
      if (cancelled) return;
      if (failure.status === 401) setSession(null);
      else setError(failure.message);
    });
    return () => { cancelled = true; };
  }, [reload]);

  useEffect(() => {
    if (!session?.registered || showAdmin) return;
    let cancelled = false;
    setLoading(true);
    setError('');
    setFeedback(null);
    setSelection(null);

    const request = showLeaderboard ? api('/leaderboard?page=' + page).then((value) => {
      if (!cancelled) setRankingPage(value);
    }) : attemptId ? api('/attempts/' + attemptId).then((value) => {
      if (!cancelled) setAttempt(value);
    }) : api('/games?page=' + page).then((value) => {
      if (!cancelled) setGamePage(value);
    });

    request.catch((failure) => {
      if (cancelled) return;
      if (failure.status === 401) setSession(null);
      else setError(failure.message);
    }).finally(() => {
      if (!cancelled) setLoading(false);
    });
    return () => { cancelled = true; };
  }, [session, attemptId, page, reload, rankingReload, showLeaderboard, showAdmin]);

  async function perform(action, requiresSession = true) {
    setBusy(true);
    setError('');
    try {
      await action();
    } catch (failure) {
      if (requiresSession && failure.status === 401) setSession(null);
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  function authenticate(username, password) {
    perform(async () => {
      const player = await api('/' + authPage, json({ username, password }));
      setGamePage(null);
      setRankingPage(null);
      setAttempt(null);
      window.location.hash = player.admin ? '#/admin' : catalogUrl(0);
      setSession(player);
    }, false);
  }

  function signOut() {
    perform(async () => {
      await api('/session', { method: 'DELETE' });
      setSession(null);
      setAttempt(null);
      setGamePage(null);
      setRankingPage(null);
      window.location.hash = '/login';
    });
  }

  function openAttempt(id) {
    window.location.hash = '#/play/' + id + pageQuery(page);
  }

  function start(gameId) {
    const originalRoute = currentRoute();
    perform(async () => {
      const started = await api('/games/' + gameId + '/attempts?startNew=true', { method: 'POST' });
      if (currentRoute() !== originalRoute) return;
      setFeedback(null);
      setSelection(null);
      setAttempt(started);
      openAttempt(started.id);
    });
  }

  function submit(event) {
    event.preventDefault();
    if (busy || feedback) return;
    const question = attempt.nextQuestion;
    const submission = submittedAnswer(question, selection);
    if (!submission) return;
    const originalRoute = currentRoute();
    perform(async () => {
      const updated = await api('/attempts/' + attempt.id + '/answers', json({
        questionId: question.id, ...submission,
      }));
      const routeAfterSave = currentRoute();
      if (routeAfterSave !== originalRoute) {
        if (routeAfterSave.split('?')[0] === '#/games') setReload((value) => value + 1);
        return;
      }
      const answer = updated.answers.find((item) => item.questionId === question.id);
      setAttempt(updated);
      setFeedback({ question, ...answer });
    });
  }

  return (
    <div className="shell">
      <header className="header">
        <div className="header-navigation">
          <a className="wordmark" href="#/games" aria-label="JioGame home">
            <span className="brand-mark" aria-hidden="true">✦</span> JioGame
          </a>
          {session?.registered && (
            <nav aria-label="Main navigation">
              <a href="#/games" aria-current={!showLeaderboard && !showAdmin && !attemptId ? 'page' : undefined}>Games</a>
              <a href="#/leaderboard" aria-current={showLeaderboard ? 'page' : undefined}>Leaderboard</a>
              {session.admin && <a href="#/admin" aria-current={showAdmin ? 'page' : undefined}>Admin</a>}
            </nav>
          )}
        </div>
        {session?.registered && (
          <div className="account-controls">
            <span className="profile"><span aria-hidden="true">{Array.from(session.username)[0].toUpperCase()}</span>{session.username}</span>
            <button className="sign-out" disabled={busy} onClick={signOut}>Log out</button>
          </div>
        )}
      </header>
      <main className="main">
        {error && (
          <div className="message" role="alert">
            {error}
            {(session === undefined || (!showLeaderboard && !showAdmin
              && (attemptId ? attempt?.id !== attemptId : session?.registered && !currentGamePage))) && (
              <button className="text-button" onClick={() => setReload((value) => value + 1)}>Retry</button>
            )}
          </div>
        )}
        {session === undefined && !error && <p role="status">Loading JioGame…</p>}
        {session !== undefined && !session?.registered && (
          <AuthPage key={authPage} mode={authPage} guestName={session?.username} busy={busy}
            onSubmit={authenticate} artwork={<Artwork />} />
        )}
        {session?.registered && showLeaderboard && (
          <Leaderboard rows={currentRankingPage?.items ?? []} page={page} hasNext={currentRankingPage?.hasNext}
            totalPages={rankingPage?.totalPages}
            loading={loading || (!currentRankingPage && !error)} unavailable={Boolean(error)}
            onRefresh={() => setRankingReload((value) => value + 1)}
            onPageChange={(next) => { window.location.hash = '#/leaderboard' + pageQuery(next); }} />
        )}
        {session?.registered && showAdmin && (session.admin
          ? <AdminGames request={api} onSessionExpired={setSession} />
          : <p className="message" role="alert">Administrator access is required.</p>)}
        {session?.registered && !attemptId && !showLeaderboard && !showAdmin && (
          <Catalog games={currentGamePage?.items ?? []} page={page} hasNext={currentGamePage?.hasNext}
            loading={loading || (!currentGamePage && !error)} unavailable={Boolean(error && !currentGamePage)}
            busy={busy} onStart={start} onResume={openAttempt} onPageChange={(next) => { window.location.hash = catalogUrl(next); }} />
        )}
        {session?.registered && attemptId && attempt?.id !== attemptId && (
          <>
            <a className="back-link" href={catalogUrl(page)}>← Exit game</a>
            {loading && <p role="status">Loading game…</p>}
          </>
        )}
        {session?.registered && attemptId && attempt?.id === attemptId && (
          <Game
            attempt={attempt}
            selection={selection}
            feedback={feedback}
            busy={busy}
            onSelect={setSelection}
            onSubmit={submit}
            onContinue={() => { setFeedback(null); setSelection(null); }}
            onReplay={start}
            catalogHref={catalogUrl(page)}
          />
        )}
      </main>
    </div>
  );
}

export function Artwork() {
  return (
    <div className="artwork" aria-hidden="true">
      <div className="art-orbit" />
      <div className="art-tile">?</div>
      <span className="art-star">✦</span>
      <span className="art-dot" />
    </div>
  );
}

export function Catalog({ games, page = 0, hasNext, loading, unavailable, busy, onStart, onResume, onPageChange }) {
  return (
    <section aria-labelledby="catalog-title">
      <h1 id="catalog-title" className="page-title">Games</h1>
      {loading && games.length === 0 && <p role="status">Loading games…</p>}
      {!loading && !unavailable && games.length === 0 && (
        <p>{page === 0 ? 'No games are available yet.' : 'No games on this page.'}</p>
      )}
      <div className="catalog">
        {games.map((game) => (
          <article className="game-card" key={game.id}>
            <div className="game-copy">
              <p className="game-meta">{game.questionCount} questions <span>·</span> {game.maxScore} points</p>
              <h2>{game.title}</h2>
              <p>{game.description}</p>
              {game.ongoingAttemptId && (
                <p className="progress-note">{game.answeredCount} of {game.ongoingQuestionCount ?? game.questionCount} answered</p>
              )}
              <div className="game-actions">
                {game.ongoingAttemptId && (
                  <button className="primary" disabled={busy || loading} onClick={() => onResume(game.ongoingAttemptId)}>
                    Resume game <span aria-hidden="true">↗</span>
                  </button>
                )}
                <button className={game.ongoingAttemptId ? 'secondary-action' : 'primary'}
                  disabled={busy || loading} onClick={() => onStart(game.id)}>
                  Start new
                </button>
              </div>
            </div>
            <Artwork />
          </article>
        ))}
      </div>
      <Pagination label="Game pages" page={page} hasNext={hasNext} disabled={busy || loading}
        onPageChange={onPageChange} />
    </section>
  );
}

export function Game({ attempt, selection, feedback, busy, onSelect, onSubmit, onContinue, onReplay, catalogHref = '#/games' }) {
  const question = feedback?.question ?? attempt.nextQuestion;
  const questionNumber = attempt.answers.length + (feedback ? 0 : 1);
  const shownSelection = feedback ? (feedback.selectedOptions ?? feedback.value ?? feedback.selectedOption) : selection;
  const canSubmit = !feedback && question && submittedAnswer(question, selection);
  return (
    <>
      <a className="back-link" href={catalogHref}>← {attempt.completed ? 'Back to games' : 'Exit game'}</a>
      <h1 className="page-title">{attempt.title}</h1>
      <div className="play-layout">
        {attempt.completed && !feedback ? (
          <section className="question-panel result">
            <p className="game-meta">Game complete</p>
            <h2>{attempt.totalScore}<span> / {attempt.maxScore} points</span></h2>
            <p>{attempt.answers.filter((answer) => answer.points > 0).length} of {attempt.questionCount} correct</p>
            <button className="primary" disabled={busy} onClick={() => onReplay(attempt.gameId)}>Play again <span aria-hidden="true">↗</span></button>
          </section>
        ) : (
          <section className="question-panel" aria-labelledby="question-title">
            <p className="game-meta">Question {questionNumber} of {attempt.questionCount}</p>
            <div className="progress-track" aria-hidden="true">
              <span style={{ width: (attempt.answers.length / attempt.questionCount * 100) + '%' }} />
            </div>
            <h2 id="question-title">{question.prompt}</h2>
            <form onSubmit={onSubmit}>
              <QuestionInput key={question.id} question={question} selection={shownSelection}
                disabled={Boolean(feedback) || busy} onSelect={onSelect} />
              {feedback ? (
                <div className="question-footer">
                  <p role="status" className={feedback.points ? 'correct' : 'incorrect'}>
                    {feedback.points ? 'Correct' : 'Incorrect'} <strong>+{feedback.points} points</strong>
                  </p>
                  <button type="button" className="primary" onClick={onContinue}>
                    {attempt.completed ? 'See results' : 'Next question'} <span aria-hidden="true">→</span>
                  </button>
                </div>
              ) : (
                <button className="primary submit" disabled={!canSubmit || busy}>
                  {busy ? 'Scoring…' : 'Submit answer'} <span aria-hidden="true">→</span>
                </button>
              )}
            </form>
          </section>
        )}
        <aside className="score-panel" aria-label="Your scores">
          <h2>Running score</h2>
          <p className="total" aria-live="polite">{attempt.totalScore}<span> / {attempt.maxScore}</span></p>
          <ol className="score-list">
            {Array.from({ length: attempt.questionCount }, (_, index) => (
              <li key={index}>
                <span>Question {index + 1}</span>
                <strong>{attempt.answers[index] ? '+' + attempt.answers[index].points : '—'}</strong>
              </li>
            ))}
          </ol>
        </aside>
      </div>
    </>
  );
}
