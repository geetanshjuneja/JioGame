import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import Leaderboard from '../Leaderboard.jsx';

describe('Leaderboard', () => {
  it('renders ranks and scores in the order returned by the API', () => {
    render(<Leaderboard rows={[
      { rank: 1, username: 'Zoe', gamesCompleted: 2, score: 90 },
      { rank: 2, username: 'Ada', gamesCompleted: 1, score: 50 },
    ]} />);

    const rows = within(screen.getByRole('table', { name: 'Top 100 players' })).getAllByRole('row');
    expect(within(rows[1]).getByRole('rowheader', { name: 'Zoe' })).toBeVisible();
    expect(within(rows[1]).getByText('90')).toBeVisible();
    expect(within(rows[2]).getByRole('rowheader', { name: 'Ada' })).toBeVisible();
  });

  it('shows loading and empty states and allows a refresh', async () => {
    const user = userEvent.setup();
    const refresh = vi.fn();
    const { rerender } = render(<Leaderboard rows={[]} loading onRefresh={refresh} />);
    expect(screen.getByRole('status')).toHaveTextContent('Loading leaderboard');
    expect(screen.getByRole('button', { name: 'Refresh' })).toBeDisabled();

    rerender(<Leaderboard rows={[]} onRefresh={refresh} />);
    expect(screen.getByText('No one has completed a game yet.')).toBeVisible();
    await user.click(screen.getByRole('button', { name: 'Refresh' }));
    expect(refresh).toHaveBeenCalledOnce();

    rerender(<Leaderboard rows={[]} unavailable onRefresh={refresh} />);
    expect(screen.queryByText('No one has completed a game yet.')).not.toBeInTheDocument();
  });
  it('allows navigation back from an empty later page', async () => {
    const user = userEvent.setup();
    const changePage = vi.fn();
    render(<Leaderboard rows={[]} page={2} onPageChange={changePage} />);

    expect(screen.getByText('No ranked players on this page.')).toBeVisible();
    expect(screen.getByText('Page 3')).toBeVisible();
    expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Previous' }));
    expect(changePage).toHaveBeenCalledWith(1);
  });

});
