import { useId } from 'react';

const types = [
  ['SINGLE_CORRECT', 'Single correct'],
  ['TRUE_FALSE', 'True or false'],
  ['MULTI_CORRECT', 'Multiple correct'],
  ['EQUALITY_MATCH', 'Numeric equality'],
];

export default function AdminQuestion({ question, number, onChange, onRemove }) {
  const group = useId();
  const type = question.type ?? 'SINGLE_CORRECT';
  const multi = type === 'MULTI_CORRECT';
  const numeric = type === 'EQUALITY_MATCH';
  const binary = type === 'TRUE_FALSE';
  const options = binary ? ['True', 'False'] : question.options;
  const correctOptions = question.correctOptions ?? [];

  function update(fields) {
    onChange({ ...question, ...fields });
  }

  function changeType(value) {
    const nextOptions = value === 'TRUE_FALSE' ? ['True', 'False'] : value === 'EQUALITY_MATCH' ? [] : ['', ''];
    update({ type: value, options: nextOptions, correctOption: null, correctOptions: [], expectedValue: '' });
  }

  function removeOption(index) {
    const shift = (position) => position > index ? position - 1 : position;
    update({
      options: options.filter((_, position) => position !== index),
      correctOption: question.correctOption === index ? null : shift(question.correctOption),
      correctOptions: correctOptions.filter((position) => position !== index).map(shift),
    });
  }

  function pickCorrect(index, checked) {
    if (multi) {
      update({ correctOptions: checked ? [...correctOptions, index] : correctOptions.filter((value) => value !== index) });
    } else {
      update({ correctOption: index });
    }
  }

  return (
    <fieldset className="admin-question">
      <legend>Question {number}</legend>
      <div className="admin-fields">
        <label>
          Prompt
          <textarea required rows={2} maxLength={500} value={question.prompt}
            onChange={(event) => update({ prompt: event.target.value })} />
        </label>
        <label>
          Answer format
          <select value={type} onChange={(event) => changeType(event.target.value)}>
            {types.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
          </select>
        </label>
        {numeric ? (
          <label>
            Correct number
            <input inputMode="decimal" maxLength={80} required value={question.expectedValue ?? ''}
              onChange={(event) => update({ expectedValue: event.target.value })} />
          </label>
        ) : (
          <fieldset className="admin-options">
            <legend>{multi ? 'Select at least two correct answers' : 'Select the correct answer'}</legend>
            {options.map((option, index) => (
              <div className="admin-option" key={index}>
                <label className="admin-check">
                  <input type={multi ? 'checkbox' : 'radio'} name={group} required={!multi}
                    checked={multi ? correctOptions.includes(index) : question.correctOption === index}
                    onChange={(event) => pickCorrect(index, event.target.checked)} />
                  {binary ? option : `Correct ${index + 1}`}
                </label>
                {!binary && (
                  <>
                    <input aria-label={`Option ${index + 1}`} placeholder={`Option ${index + 1}`}
                      maxLength={160} required value={option} onChange={(event) => update({
                        options: options.map((value, position) => position === index ? event.target.value : value),
                      })} />
                    {options.length > 2 && (
                      <button type="button" className="text-button" aria-label={`Remove option ${index + 1}`}
                        onClick={() => removeOption(index)}>Remove</button>
                    )}
                  </>
                )}
              </div>
            ))}
            {!binary && options.length < 8 && (
              <button type="button" className="text-button" onClick={() => update({ options: [...options, ''] })}>
                Add option
              </button>
            )}
          </fieldset>
        )}
        {onRemove && (
          <button type="button" className="text-button" onClick={onRemove}>Remove question {number}</button>
        )}
      </div>
    </fieldset>
  );
}
