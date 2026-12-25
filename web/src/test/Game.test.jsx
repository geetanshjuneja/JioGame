import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { Game } from '../App.jsx';
import { attempt, nextQuestion, question, scoredAnswer } from './fixtures.js';

describe('Game', () => {
  it('requires an option and submits the current answer once selected', async () => {
    const user = userEvent.setup();
    const select = vi.fn();
    const submit = vi.fn((event) => event.preventDefault());
    const { rerender } = render(<Game attempt={attempt} selection={null} onSelect={select} onSubmit={submit} />);

    expect(screen.getByRole('heading', { name: question.prompt })).toBeVisible();
    expect(screen.getByRole('button', { name: 'Submit answer' })).toBeDisabled();
    await user.click(screen.getByRole('radio', { name: 'Mars' }));
    expect(select).toHaveBeenCalledWith(1);

    rerender(<Game attempt={attempt} selection={1} onSubmit={submit} />);
    expect(screen.getByRole('radio', { name: 'Mars' })).toBeChecked();
    await user.click(screen.getByRole('button', { name: 'Submit answer' }));
    expect(submit).toHaveBeenCalledOnce();
  });

  it.each([[10, 'Correct'], [0, 'Incorrect']])('shows feedback and scores for a %i-point answer', async (points, label) => {
    const user = userEvent.setup();
    const advance = vi.fn();
    const answer = { ...scoredAnswer, points };
    render(<Game
      attempt={{ ...attempt, totalScore: points, answers: [answer], nextQuestion }}
      feedback={{ ...answer, question }}
      onContinue={advance}
    />);

    expect(screen.getByRole('status')).toHaveTextContent(label + ' +' + points + ' points');
    expect(screen.getByRole('radio', { name: 'Mars' })).toBeDisabled();
    const scores = within(screen.getByRole('complementary', { name: 'Your scores' }));
    expect(scores.getByText('+' + points)).toBeVisible();
    expect(scores.getByRole('list')).toHaveTextContent('Question 2—');
    await user.click(screen.getByRole('button', { name: 'Next question' }));
    expect(advance).toHaveBeenCalledOnce();
  });

  it('lets the player see results after the final answer and then replay', async () => {
    const user = userEvent.setup();
    const advance = vi.fn();
    const replay = vi.fn();
    const wrong = { questionId: nextQuestion.id, selectedOption: 1, points: 0 };
    const completed = { ...attempt, totalScore: 10, nextQuestion: null, completed: true, answers: [scoredAnswer, wrong] };
    const { rerender } = render(<Game attempt={completed} feedback={{ ...wrong, question: nextQuestion }} onContinue={advance} />);

    await user.click(screen.getByRole('button', { name: 'See results' }));
    expect(advance).toHaveBeenCalledOnce();

    rerender(<Game attempt={completed} onReplay={replay} />);
    expect(screen.getByRole('heading', { name: /^10\s*\/\s*20 points$/ })).toBeVisible();
    expect(screen.getByText('1 of 2 correct')).toBeVisible();
    await user.click(screen.getByRole('button', { name: 'Play again' }));
    expect(replay).toHaveBeenCalledWith(attempt.gameId);
  });
});
