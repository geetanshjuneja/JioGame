export default function Pagination({ label, page, hasNext, disabled, onPageChange }) {
  if (page === 0 && !hasNext) return null;

  return (
    <nav className="pagination" aria-label={label}>
      <button type="button" className="sign-out" disabled={disabled || page === 0}
        onClick={() => onPageChange(page - 1)}>Previous</button>
      <span aria-live="polite">Page {page + 1}</span>
      <button type="button" className="sign-out" disabled={disabled || !hasNext}
        onClick={() => onPageChange(page + 1)}>Next</button>
    </nav>
  );
}
