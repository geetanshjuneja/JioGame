export default function QuestionInput({ question, selection, disabled, onSelect }) {
  if (question.type === 'EQUALITY_MATCH') {
    return (
      <fieldset className="options number-answer" disabled={disabled}>
        <label htmlFor="numeric-answer">Your answer</label>
        <input id="numeric-answer" type="text" inputMode="decimal" maxLength={80}
          autoComplete="off" aria-describedby="numeric-hint" value={selection ?? ''}
          onChange={(event) => onSelect(event.target.value)} />
        <small id="numeric-hint">Enter a number, such as 4 or 2.5.</small>
      </fieldset>
    );
  }

  const multiple = question.type === 'MULTI_CORRECT';
  const selectedOptions = multiple ? (selection ?? []) : [];
  return (
    <fieldset disabled={disabled} aria-labelledby="question-title" className="options">
      {multiple && <p className="option-hint">Select all correct answers.</p>}
      {question.options.map((option, index) => {
        const checked = multiple ? selectedOptions.includes(index) : selection === index;

        function select(event) {
          if (multiple) {
            onSelect(event.target.checked
              ? [...selectedOptions, index]
              : selectedOptions.filter((selected) => selected !== index));
          } else {
            onSelect(index);
          }
        }

        return (
          <label className="option" key={index} data-selected={checked}>
            <input type={multiple ? 'checkbox' : 'radio'} name="option" checked={checked} onChange={select} />
            <span className="option-letter" aria-hidden="true">{multiple && checked ? '✓' : String.fromCharCode(65 + index)}</span>
            <span>{option}</span>
          </label>
        );
      })}
    </fieldset>
  );
}
