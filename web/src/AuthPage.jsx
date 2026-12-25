import { useState } from 'react';

export default function AuthPage({ mode, guestName, busy, onSubmit, artwork }) {
  const registering = mode === 'register';
  const [username, setUsername] = useState(guestName ?? '');
  const [password, setPassword] = useState('');
  const [confirmation, setConfirmation] = useState('');

  function submit(event) {
    event.preventDefault();
    onSubmit(username, password);
  }

  return (
    <section className="welcome auth-page" aria-labelledby="auth-title">
      <div className="welcome-copy">
        <h1 id="auth-title">{registering ? 'Create an account' : 'Log in'}</h1>
        <p>{registering
          ? (guestName ? 'Create an account to keep your saved game progress.' : 'Sign up to play and save your game progress.')
          : 'Log in to pick up where you left off.'}</p>
        <form onSubmit={submit}>
          <label htmlFor="username">Username</label>
          <input id="username" name="username" value={username} onChange={(event) => setUsername(event.target.value)}
            minLength={2} maxLength={48} required placeholder="Enter your username" autoComplete="username" />
          {registering && <small>2–24 letters, numbers, underscores, or hyphens</small>}

          <label htmlFor="password">Password</label>
          <input id="password" name="password" type="password" value={password}
            onChange={(event) => setPassword(event.target.value)}
            required maxLength={256} minLength={registering ? 12 : undefined}
            placeholder={registering ? 'Choose a password' : 'Enter your password'}
            autoComplete={registering ? 'new-password' : 'current-password'}
            aria-describedby={registering ? 'password-hint' : undefined} />
          {registering && <small id="password-hint">12–128 characters</small>}

          {registering && <>
            <label htmlFor="confirmation">Confirm password</label>
            <input id="confirmation" name="confirmation" type="password" required maxLength={256}
              value={confirmation} onChange={(event) => setConfirmation(event.target.value)}
              placeholder="Re-enter your password" autoComplete="new-password"
              aria-invalid={Boolean(confirmation && confirmation !== password)} />
            {confirmation && confirmation !== password && <small className="incorrect">Passwords must match.</small>}
          </>}

          <button className="primary" disabled={busy || (registering && password !== confirmation)}>
            {busy ? (registering ? 'Creating account…' : 'Logging in…') : (registering ? 'Create account' : 'Log in')}
            <span aria-hidden="true">↗</span>
          </button>
        </form>
        <p className="auth-switch">
          {registering ? 'Already have an account? ' : 'New to JioGame? '}
          <a href={registering ? '#/login' : '#/register'}>{registering ? 'Log in' : 'Create an account'}</a>
        </p>
      </div>
      {artwork}
    </section>
  );
}
