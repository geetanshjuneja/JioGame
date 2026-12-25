import { useState } from 'react';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import QuestionInput from '../QuestionInput.jsx';

function TestInput({ question, onSelect }) {
  const [selection, setSelection] = useState(null);
  return <QuestionInput question={question} selection={selection}
    onSelect={(value) => { setSelection(value); onSelect(value); }} />;
}

describe('QuestionInput', () => {
  it('uses an exclusive radio group for true or false', async () => {
    const user = userEvent.setup();
    const select = vi.fn();
    render(<TestInput question={{ type: 'TRUE_FALSE', options: ['True', 'False'] }} onSelect={select} />);

    await user.click(screen.getByRole('radio', { name: 'True' }));
    await user.click(screen.getByRole('radio', { name: 'False' }));
    expect(screen.getByRole('radio', { name: 'True' })).not.toBeChecked();
    expect(screen.getByRole('radio', { name: 'False' })).toBeChecked();
    expect(select.mock.calls).toEqual([[0], [1]]);
  });

  it('supports checking and unchecking several answers', async () => {
    const user = userEvent.setup();
    const select = vi.fn();
    render(<TestInput question={{ type: 'MULTI_CORRECT', options: ['Nine', 'Ten', 'Twelve'] }} onSelect={select} />);

    await user.click(screen.getByRole('checkbox', { name: 'Twelve' }));
    await user.click(screen.getByRole('checkbox', { name: 'Nine' }));
    expect(screen.getByRole('checkbox', { name: 'Twelve' })).toBeChecked();
    expect(screen.getByRole('checkbox', { name: 'Nine' })).toBeChecked();
    await user.click(screen.getByRole('checkbox', { name: 'Twelve' }));
    expect(select.mock.calls).toEqual([[[2]], [[2, 0]], [[0]]]);
  });

  it('uses a labelled decimal input and locks a submitted value for feedback', async () => {
    const user = userEvent.setup();
    const select = vi.fn();
    const question = { type: 'EQUALITY_MATCH', options: [] };
    const { rerender } = render(<TestInput question={question} onSelect={select} />);

    const input = screen.getByRole('textbox', { name: 'Your answer' });
    expect(input).toHaveAttribute('inputmode', 'decimal');
    await user.type(input, '-2.50');
    expect(select).toHaveBeenLastCalledWith('-2.50');

    rerender(<QuestionInput question={question} selection="-2.5" disabled onSelect={select} />);
    expect(screen.getByRole('textbox', { name: 'Your answer' })).toBeDisabled();
  });
});
