import { useState } from 'react';

function PagePicker({ page, totalPages, disabled, onPageChange }) {
  const [target, setTarget] = useState(page < totalPages ? String(page + 1) : '');

  function submit(event) {
    event.preventDefault();
    const requested = Number(target);
    if (Number.isSafeInteger(requested) && requested >= 1 && requested <= totalPages) {
      onPageChange(requested - 1);
    }
  }

  return (
    <form className="page-picker" onSubmit={submit}>
      <label>
        <span>Page</span>
        <input type="number" aria-label="Go to page" min={1} max={totalPages} required
          disabled={disabled} value={target} onChange={(event) => setTarget(event.target.value)} />
      </label>
      <span>of {totalPages}</span>
      <button type="submit" className="sign-out" disabled={disabled}>Go</button>
    </form>
  );
}

export default function Pagination({ label, page, hasNext, totalPages, disabled, onPageChange }) {
  if (page === 0 && !hasNext && !(totalPages > 1)) return null;

  return (
    <nav className="pagination" aria-label={label}>
      <button type="button" className="sign-out" disabled={disabled || page === 0}
        onClick={() => onPageChange(page - 1)}>Previous</button>
      {totalPages > 0 ? (
        <PagePicker key={page} page={page} totalPages={totalPages} disabled={disabled} onPageChange={onPageChange} />
      ) : <span aria-live="polite">Page {page + 1}</span>}
      <button type="button" className="sign-out" disabled={disabled || !hasNext}
        onClick={() => onPageChange(page + 1)}>Next</button>
    </nav>
  );
}
