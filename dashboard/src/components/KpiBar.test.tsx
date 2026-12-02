import { screen } from '@testing-library/react';
import { renderWithClient } from '../test/render';
import { KpiBar } from './KpiBar';

describe('KpiBar', () => {
  it('AC-008-06: shows open alerts by severity, review load and last-hour outcomes', async () => {
    renderWithClient(<KpiBar liveAlertsPerMinute={4} />);

    await screen.findByText('53'); // wait for the stats request to resolve
    expect(screen.getByRole('group', { name: /open alerts/i })).toHaveTextContent('49');
    expect(screen.getByRole('group', { name: /high severity/i })).toHaveTextContent('7');
    expect(screen.getByRole('group', { name: /under review/i })).toHaveTextContent('4');
    expect(screen.getByRole('group', { name: /raised.*last hour/i })).toHaveTextContent('53');
    expect(screen.getByRole('group', { name: /confirmed.*last hour/i })).toHaveTextContent('9');
    expect(screen.getByRole('group', { name: /false positives/i })).toHaveTextContent('6');
    expect(screen.getByRole('group', { name: /live alerts.*per min/i })).toHaveTextContent('4');
  });
});
