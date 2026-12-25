import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import AdminGames from '../AdminGames.jsx';

describe('AdminGames', () => {
  it('creates a game with questions and loads and updates the saved definition', async () => {
    const user = userEvent.setup();
    const request = vi.fn(async (path, options) => {
      if (options?.method === 'POST') {
        return { ...JSON.parse(options.body), id: 'new-game', revision: 1 };
      }
      if (options?.method === 'PUT') {
        return { ...JSON.parse(options.body), id: 'new-game', revision: 2 };
      }
      if (path === '/admin/games/new-game') {
        const created = request.mock.calls.find(([, options]) => options?.method === 'POST');
        return { ...JSON.parse(created[1].body), id: 'new-game', revision: 1 };
      }
      return [];
    });
    render(<AdminGames request={request} onSessionExpired={vi.fn()} />);

    await user.type(screen.getByLabelText('Game title'), 'Number practice');
    await user.type(screen.getByLabelText('Description'), 'A short game');
    const first = within(screen.getByRole('group', { name: 'Question 1' }));
    await user.type(first.getByLabelText('Prompt'), 'Pick the largest');
    await user.type(first.getByLabelText('Option 1'), 'Two');
    await user.type(first.getByLabelText('Option 2'), 'Three');
    await user.click(first.getByRole('radio', { name: 'Correct 2' }));

    await user.click(screen.getByRole('button', { name: 'Add question' }));
    const second = within(screen.getByRole('group', { name: 'Question 2' }));
    await user.selectOptions(second.getByLabelText('Answer format'), 'EQUALITY_MATCH');
    await user.type(second.getByLabelText('Prompt'), 'What is 2 + 2?');
    await user.type(second.getByLabelText('Correct number'), '4');
    await user.click(screen.getByRole('button', { name: 'Save game' }));

    expect(await screen.findByText('Game saved.')).toBeVisible();
    const [, created] = request.mock.calls.find(([, options]) => options?.method === 'POST');
    expect(JSON.parse(created.body).questions).toEqual([
      expect.objectContaining({ type: 'SINGLE_CORRECT', correctOption: 1 }),
      expect.objectContaining({ type: 'EQUALITY_MATCH', expectedValue: '4' }),
    ]);

    await user.click(screen.getByRole('button', { name: 'Number practice' }));
    expect(await screen.findByRole('heading', { name: 'Edit game' })).toBeVisible();
    const prompt = within(screen.getByRole('group', { name: 'Question 2' })).getByLabelText('Prompt');
    await user.clear(prompt);
    await user.type(prompt, 'Calculate 2 + 2');
    await user.click(screen.getByRole('button', { name: 'Save game' }));

    expect(await screen.findByText('Game saved.')).toBeVisible();
    const [path, updated] = request.mock.calls.find(([, options]) => options?.method === 'PUT');
    expect(path).toBe('/admin/games/new-game');
    expect(JSON.parse(updated.body)).toMatchObject({
      revision: 1,
      questions: [expect.any(Object), expect.objectContaining({ prompt: 'Calculate 2 + 2' })],
    });
  });
});
