import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { Catalog } from '../App.jsx';
import { game } from './fixtures.js';

describe('Catalog', () => {
  it('distinguishes a loading catalog from an empty catalog', () => {
    const { rerender } = render(<Catalog games={[]} loading />);
    expect(screen.getByRole('status')).toHaveTextContent('Loading games');
    expect(screen.queryByText('No games are available yet.')).not.toBeInTheDocument();
    rerender(<Catalog games={[]} />);
    expect(screen.getByText('No games are available yet.')).toBeVisible();
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
  });

  it('shows game information and starts or resumes the selected game', async () => {
    const user = userEvent.setup();
    const start = vi.fn();
    const resume = vi.fn();
    const { rerender } = render(<Catalog games={[game]} onStart={start} />);
    expect(screen.getByRole('heading', { name: game.title })).toBeVisible();
    expect(screen.getByText(game.description)).toBeVisible();
    expect(screen.getByText(/2 questions/)).toHaveTextContent('2 questions · 20 points');
    expect(screen.queryByRole('button', { name: 'Resume game' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Start new' }));

    rerender(<Catalog games={[{ ...game, ongoingAttemptId: 'abc-123', answeredCount: 1 }]}
      onStart={start} onResume={resume} />);
    expect(screen.getByText('1 of 2 answered')).toBeVisible();
    await user.click(screen.getByRole('button', { name: 'Resume game' }));
    expect(resume).toHaveBeenCalledWith('abc-123');
    await user.click(screen.getByRole('button', { name: 'Start new' }));
    expect(start.mock.calls).toEqual([[game.id], [game.id]]);
  });

  it('disables play actions while a request is in flight', () => {
    render(<Catalog games={[game]} busy />);
    expect(screen.getByRole('button', { name: 'Start new' })).toBeDisabled();
  });

  it('lets the player go back when a requested page is empty', async () => {
    const user = userEvent.setup();
    const changePage = vi.fn();
    render(<Catalog games={[]} page={3} hasNext={false} onPageChange={changePage} />);

    expect(screen.getByText('No games on this page.')).toBeVisible();
    expect(screen.getByText('Page 4')).toBeVisible();
    expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Previous' }));
    expect(changePage).toHaveBeenCalledWith(2);
  });

});
