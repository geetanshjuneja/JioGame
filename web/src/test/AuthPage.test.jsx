import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import AuthPage from '../AuthPage.jsx';

describe('AuthPage', () => {
  it('shows the login form and submits the entered credentials', async () => {
    const user = userEvent.setup();
    const submit = vi.fn();
    render(<AuthPage mode="login" onSubmit={submit} />);

    expect(screen.getByRole('heading', { name: 'Log in' })).toBeVisible();
    expect(screen.getByRole('link', { name: 'Create an account' })).toHaveAttribute('href', '#/register');
    expect(screen.queryByLabelText('Confirm password')).not.toBeInTheDocument();
    expect(screen.getByLabelText('Password')).toHaveAttribute('autocomplete', 'current-password');
    await user.type(screen.getByLabelText('Username'), 'GamePlayer');
    await user.type(screen.getByLabelText('Password'), 'a-test-password');
    await user.click(screen.getByRole('button', { name: 'Log in' }));

    expect(submit).toHaveBeenCalledWith('GamePlayer', 'a-test-password');
  });

  it('prefills a guest name and blocks a registration with mismatched passwords', async () => {
    const user = userEvent.setup();
    const submit = vi.fn();
    render(<AuthPage mode="register" guestName="ReturningGuest" onSubmit={submit} />);

    expect(screen.getByLabelText('Username')).toHaveValue('ReturningGuest');
    expect(screen.getByText(/keep your saved game progress/)).toBeVisible();
    expect(screen.getByRole('link', { name: 'Log in' })).toHaveAttribute('href', '#/login');
    await user.type(screen.getByLabelText('Password', { exact: true }), 'a-test-password');
    await user.type(screen.getByLabelText('Confirm password'), 'another-password');
    expect(screen.getByText('Passwords must match.')).toBeVisible();
    expect(screen.getByRole('button', { name: 'Create account' })).toBeDisabled();
    expect(submit).not.toHaveBeenCalled();

    await user.clear(screen.getByLabelText('Confirm password'));
    await user.type(screen.getByLabelText('Confirm password'), 'a-test-password');
    await user.click(screen.getByRole('button', { name: 'Create account' }));
    expect(submit).toHaveBeenCalledOnce();
    expect(submit).toHaveBeenCalledWith('ReturningGuest', 'a-test-password');
  });

  it('disables a submission while authentication is in flight', () => {
    render(<AuthPage mode="login" busy onSubmit={vi.fn()} />);
    expect(screen.getByRole('button', { name: 'Logging in…' })).toBeDisabled();
  });
});
