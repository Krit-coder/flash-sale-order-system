import { HttpErrorResponse } from '@angular/common/http';

export function describeError(err: HttpErrorResponse): string {
  switch (err.status) {
    case 0:
      return 'Cannot reach the server. Is the API gateway running?';
    case 400: {
      const errors = err.error?.errors as Record<string, string> | undefined;
      return errors ? Object.values(errors).join(' · ') : (err.error?.detail ?? 'Invalid request.');
    }
    case 404:
      return err.error?.detail ?? 'Not found.';
    case 409:
      return err.error?.detail ?? 'Conflict: this Idempotency-Key was already used for a different order.';
    case 429:
      return 'Too many orders: each buyer gets a burst of 3, then 1 per second. Wait a moment and try again.';
    case 503:
      return 'A backend service is unavailable right now (circuit breaker). Try again shortly.';
    default:
      return err.error?.detail ?? `Unexpected error (${err.status}).`;
  }
}
