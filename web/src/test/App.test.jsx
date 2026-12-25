import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { App } from '../App.jsx';
import { attempt, game, nextQuestion, question, scoredAnswer } from './fixtures.js';

const player = { username: 'GamePlayer', registered: true };
const firstPage = { items: [game], page: 0, size: 4, hasNext: false };
const denied = { status: 401, body: { message: 'Incorrect username or password.' } };

function mockApi(routes) {
  const fetch = vi.fn(async (url, { method = 'GET' } = {}) => {
    const route = routes[method + ' ' + url];
    if (!route) throw new Error('Unexpected request to ' + method + ' ' + url);
    const { status = 200, body } = typeof route === 'function' ? route() : route;
    return new Response(body === undefined ? null : JSON.stringify(body), { status });
  });
  vi.stubGlobal('fetch', fetch);
  return fetch;
}

async function enterCredentials(user) {
  await user.type(screen.getByLabelText('Username'), player.username);
  await user.type(screen.getByLabelText('Password', { exact: true }), 'a-test-password');
}

describe('App', () => {
  it('uses the login API and clears the catalog on logout', async () => {
    const user = userEvent.setup();
    const fetch = mockApi({
      'GET /api/session': denied,
      'POST /api/login': { body: player },
      'GET /api/games?page=0': { body: firstPage },
      'DELETE /api/session': { status: 204 },
    });

    render(<App />);
    await screen.findByRole('heading', { name: 'Log in' });
    expect(screen.queryByRole('heading', { name: 'Games' })).not.toBeInTheDocument();
    await enterCredentials(user);
    await user.click(screen.getByRole('button', { name: 'Log in' }));
    expect(await screen.findByRole('heading', { name: 'Quick Trivia' })).toBeVisible();
    const login = fetch.mock.calls.find(([url]) => url === '/api/login');
    expect(JSON.parse(login[1].body)).toEqual({ username: player.username, password: 'a-test-password' });

    await user.click(screen.getByRole('button', { name: 'Log out' }));
    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeVisible();
    expect(screen.queryByRole('heading', { name: 'Quick Trivia' })).not.toBeInTheDocument();
  });

  it('keeps the login form visible and shows the API error for invalid credentials', async () => {
    const user = userEvent.setup();
    mockApi({ 'GET /api/session': denied, 'POST /api/login': denied });

    render(<App />);
    await screen.findByRole('heading', { name: 'Log in' });
    await enterCredentials(user);
    await user.click(screen.getByRole('button', { name: 'Log in' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Incorrect username or password.');
    expect(screen.getByRole('heading', { name: 'Log in' })).toBeVisible();
  });

  it('shows registration for a legacy session and calls the registration endpoint', async () => {
    const user = userEvent.setup();
    const fetch = mockApi({
      'GET /api/session': { body: { username: player.username, registered: false } },
      'POST /api/register': { status: 201, body: player },
      'GET /api/games?page=0': { body: firstPage },
    });

    render(<App />);
    expect(await screen.findByRole('heading', { name: 'Create an account' })).toBeVisible();
    expect(screen.getByLabelText('Username')).toHaveValue(player.username);
    await user.type(screen.getByLabelText('Password', { exact: true }), 'a-test-password');
    await user.type(screen.getByLabelText('Confirm password'), 'a-test-password');
    await user.click(screen.getByRole('button', { name: 'Create account' }));

    expect(await screen.findByRole('heading', { name: 'Quick Trivia' })).toBeVisible();
    expect(fetch).toHaveBeenCalledWith('/api/register', expect.objectContaining({ method: 'POST' }));
  });

  it('navigates to another catalog page and returns to it after opening a game', async () => {
    const user = userEvent.setup();
    const logic = { ...game, id: 'logic-sprint', title: 'Logic Sprint' };
    const logicAttempt = { ...attempt, gameId: logic.id, title: logic.title };
    const fetch = mockApi({
      'GET /api/session': { body: player },
      'GET /api/games?page=0': { body: { ...firstPage, hasNext: true } },
      'GET /api/games?page=1': { body: { items: [logic], page: 1, size: 4, hasNext: false } },
      'POST /api/games/logic-sprint/attempts?startNew=true': { body: logicAttempt },
      ['GET /api/attempts/' + logicAttempt.id]: { body: logicAttempt },
    });
    render(<App />);

    expect(await screen.findByRole('heading', { name: 'Quick Trivia' })).toBeVisible();
    expect(screen.getByRole('button', { name: 'Previous' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Next' }));
    expect(await screen.findByRole('heading', { name: 'Logic Sprint' })).toBeVisible();
    expect(screen.queryByRole('heading', { name: 'Quick Trivia' })).not.toBeInTheDocument();
    expect(screen.getByText('Page 2')).toBeVisible();
    expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled();

    await user.click(screen.getByRole('button', { name: 'Start new' }));
    expect(await screen.findByRole('heading', { name: question.prompt })).toBeVisible();
    await screen.findByRole('link', { name: '← Exit game' });
    await user.click(screen.getByRole('link', { name: '← Exit game' }));
    expect(await screen.findByText('Page 2')).toBeVisible();

    await user.click(screen.getByRole('button', { name: 'Previous' }));
    expect(await screen.findByRole('heading', { name: 'Quick Trivia' })).toBeVisible();
    expect(fetch).toHaveBeenCalledWith('/api/games?page=1', expect.anything());
  });

  it('resumes the saved attempt or starts a fresh one from the same game card', async () => {
    const user = userEvent.setup();
    const saved = { ...attempt, totalScore: 10, answers: [scoredAnswer], nextQuestion };
    const fresh = { ...attempt, id: 'abc-456' };
    const fetch = mockApi({
      'GET /api/session': { body: player },
      'GET /api/games?page=0': {
        body: { ...firstPage, items: [{ ...game, answeredCount: 1, ongoingAttemptId: saved.id }] },
      },
      ['GET /api/attempts/' + saved.id]: { body: saved },
      ['GET /api/attempts/' + fresh.id]: { body: fresh },
      'POST /api/games/quick-trivia/attempts?startNew=true': { body: fresh },
    });
    render(<App />);

    await user.click(await screen.findByRole('button', { name: 'Resume game' }));
    expect(await screen.findByRole('heading', { name: nextQuestion.prompt })).toBeVisible();
    expect(within(screen.getByRole('complementary')).getByText('+10')).toBeVisible();
    expect(fetch).not.toHaveBeenCalledWith('/api/games/quick-trivia/attempts?startNew=true', expect.anything());

    await user.click(screen.getByRole('link', { name: '← Exit game' }));
    await user.click(await screen.findByRole('button', { name: 'Start new' }));
    expect(await screen.findByRole('heading', { name: question.prompt })).toBeVisible();
    expect(within(screen.getByRole('complementary')).queryByText('+10')).not.toBeInTheDocument();
    expect(fetch).toHaveBeenCalledWith('/api/games/quick-trivia/attempts?startNew=true',
      expect.objectContaining({ method: 'POST' }));
  });

  it('loads an attempt from its URL and renders the result of a submitted answer', async () => {
    const user = userEvent.setup();
    window.history.replaceState(null, '', '/#/play/' + attempt.id);
    const fetch = mockApi({
      'GET /api/session': { body: player },
      ['GET /api/attempts/' + attempt.id]: { body: attempt },
      ['POST /api/attempts/' + attempt.id + '/answers']: {
        body: { ...attempt, totalScore: 10, answers: [scoredAnswer], nextQuestion },
      },
    });

    render(<App />);
    expect(await screen.findByRole('heading', { name: question.prompt })).toBeVisible();
    await user.click(screen.getByRole('radio', { name: 'Mars' }));
    await user.click(screen.getByRole('button', { name: 'Submit answer' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Correct +10 points');
    expect(within(screen.getByRole('complementary')).getByText('+10')).toBeVisible();
    const submission = fetch.mock.calls.find(([url]) => url.endsWith('/answers'));
    expect(JSON.parse(submission[1].body)).toEqual({ questionId: question.id, selectedOption: 1 });
    await user.click(screen.getByRole('button', { name: 'Next question' }));
    expect(screen.getByRole('heading', { name: nextQuestion.prompt })).toBeVisible();
  });

  it('can retry a failed session check', async () => {
    const user = userEvent.setup();
    const session = vi.fn().mockReturnValueOnce({ status: 503 }).mockReturnValue(denied);
    mockApi({ 'GET /api/session': session });

    render(<App />);
    expect(await screen.findByRole('alert')).toBeVisible();
    await user.click(screen.getByRole('button', { name: 'Retry' }));

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeVisible();
    expect(session).toHaveBeenCalledTimes(2);
  });

  it.each([
    {
      type: 'MULTI_CORRECT',
      fill: async (user) => {
        await user.click(screen.getByRole('checkbox', { name: 'Venus' }));
        await user.click(screen.getByRole('checkbox', { name: 'Mars' }));
      },
      sent: { selectedOptions: [0, 1] },
    },
    {
      type: 'EQUALITY_MATCH',
      fill: async (user) => user.type(screen.getByRole('textbox', { name: 'Your answer' }), '2.50'),
      sent: { value: '2.50' },
    },
  ])('sends the matching answer payload for $type', async ({ type, fill, sent }) => {
    const user = userEvent.setup();
    window.history.replaceState(null, '', '/#/play/' + attempt.id);
    const fetch = mockApi({
      'GET /api/session': { body: player },
      ['GET /api/attempts/' + attempt.id]: {
        body: { ...attempt, nextQuestion: { ...question, type } },
      },
      ['POST /api/attempts/' + attempt.id + '/answers']: {
        body: { ...attempt, totalScore: 10, answers: [{ questionId: question.id, points: 10, ...sent }], nextQuestion },
      },
    });

    render(<App />);
    expect(await screen.findByRole('button', { name: 'Submit answer' })).toBeDisabled();
    await fill(user);
    await user.click(screen.getByRole('button', { name: 'Submit answer' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Correct +10 points');
    const submission = fetch.mock.calls.find(([url]) => url.endsWith('/answers'));
    expect(JSON.parse(submission[1].body)).toEqual({ questionId: question.id, ...sent });
  });


  it('opens the leaderboard and retries a temporarily unavailable ranking', async () => {
    const user = userEvent.setup();
    const readRanking = vi.fn().mockReturnValueOnce({
      status: 503, body: { message: 'The leaderboard is temporarily unavailable.' },
    }).mockReturnValue({
      body: { items: [{ rank: 1, username: 'GamePlayer', score: 90, gamesCompleted: 2 }], page: 0, size: 10, hasNext: false },
    });
    mockApi({
      'GET /api/session': { body: player },
      'GET /api/games?page=0': { body: firstPage },
      'GET /api/leaderboard?page=0': readRanking,
    });
    render(<App />);

    await user.click(await screen.findByRole('link', { name: 'Leaderboard' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('temporarily unavailable');
    await user.click(screen.getByRole('button', { name: 'Refresh' }));
    const table = await screen.findByRole('table', { name: 'Ranked players' });
    expect(within(table).getByRole('rowheader', { name: 'GamePlayer' })).toBeVisible();
    expect(within(table).getByText('90')).toBeVisible();
    expect(readRanking).toHaveBeenCalledTimes(2);
  });

  it('navigates between leaderboard pages and refreshes the current page', async () => {
    const user = userEvent.setup();
    const first = { rank: 1, username: 'Leader', score: 90, gamesCompleted: 2 };
    const next = { rank: 11, username: 'Challenger', score: 50, gamesCompleted: 1 };
    window.history.replaceState(null, '', '/#/leaderboard');
    const readSecond = vi.fn().mockReturnValue({
      body: { items: [next], page: 1, size: 10, hasNext: false },
    });
    const fetch = mockApi({
      'GET /api/session': { body: player },
      'GET /api/leaderboard?page=0': { body: { items: [first], page: 0, size: 10, hasNext: true } },
      'GET /api/leaderboard?page=1': readSecond,
    });
    render(<App />);

    expect(await screen.findByRole('rowheader', { name: 'Leader' })).toBeVisible();
    expect(screen.getByRole('button', { name: 'Previous' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Next' }));

    const row = await screen.findByRole('rowheader', { name: 'Challenger' });
    expect(within(row.closest('tr')).getByText('11')).toBeVisible();
    expect(screen.queryByRole('rowheader', { name: 'Leader' })).not.toBeInTheDocument();
    expect(window.location.hash).toBe('#/leaderboard?page=1');
    expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled();

    await user.click(screen.getByRole('button', { name: 'Refresh' }));
    expect(readSecond).toHaveBeenCalledTimes(2);
    await user.click(screen.getByRole('button', { name: 'Previous' }));
    expect(await screen.findByRole('rowheader', { name: 'Leader' })).toBeVisible();
    expect(fetch).toHaveBeenCalledWith('/api/leaderboard?page=1', expect.anything());
  });

  it('loads a selected leaderboard page without fetching the intervening pages', async () => {
    const user = userEvent.setup();
    window.history.replaceState(null, '', '/#/leaderboard');
    const fetch = mockApi({
      'GET /api/session': { body: player },
      'GET /api/leaderboard?page=0': { body: {
        items: [{ rank: 1, username: 'Leader', score: 90, gamesCompleted: 2 }],
        page: 0, size: 10, hasNext: true, totalPages: 11,
      } },
      'GET /api/leaderboard?page=10': { body: {
        items: [{ rank: 101, username: 'Final player', score: 10, gamesCompleted: 1 }],
        page: 10, size: 10, hasNext: false, totalPages: 11,
      } },
    });
    render(<App />);

    const picker = await screen.findByRole('spinbutton', { name: 'Go to page' });
    await user.clear(picker);
    await user.type(picker, '11');
    await user.click(screen.getByRole('button', { name: 'Go' }));

    expect(await screen.findByRole('rowheader', { name: 'Final player' })).toBeVisible();
    expect(screen.getByRole('spinbutton', { name: 'Go to page' })).toHaveValue(11);
    expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled();
    expect(window.location.hash).toBe('#/leaderboard?page=10');
    expect(fetch.mock.calls.map(([url]) => url)).toEqual(['/api/session', '/api/leaderboard?page=0', '/api/leaderboard?page=10']);
  });

  it('shows the admin editor only for administrator sessions', async () => {
    window.history.replaceState(null, '', '/#/admin');
    const fetch = mockApi({ 'GET /api/session': { body: player } });
    render(<App />);

    expect(await screen.findByRole('alert')).toHaveTextContent('Administrator access is required.');
    expect(screen.queryByRole('link', { name: 'Admin' })).not.toBeInTheDocument();
    expect(fetch).not.toHaveBeenCalledWith('/api/admin/games', expect.anything());
  });

  it('opens the game editor from an administrator session', async () => {
    window.history.replaceState(null, '', '/#/admin');
    mockApi({
      'GET /api/session': { body: { ...player, admin: true } },
      'GET /api/admin/games': { body: [{ id: game.id, title: game.title }] },
    });
    render(<App />);

    expect(await screen.findByRole('heading', { name: 'Manage games' })).toBeVisible();
    expect(screen.getByRole('link', { name: 'Admin' })).toHaveAttribute('aria-current', 'page');
    expect(await screen.findByRole('button', { name: game.title })).toBeVisible();
  });

});
