import { render, screen } from '@testing-library/react';
import { expect, it } from 'vitest';
import { Artwork } from '../App.jsx';

it('keeps decorative artwork out of the accessibility tree', () => {
  render(<Artwork />);
  expect(screen.getByText('?').closest('[aria-hidden]')).toHaveAttribute('aria-hidden', 'true');
});
