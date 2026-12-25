import { ApiError, asApiError, NETWORK_UNAVAILABLE } from '@/shared/api';

/*
 * Files of Links that are kept on the device (Device copies, the pictures of Kept pages): when one
 * that couldn't be read is worth another try.
 */

/** Answers of a server that is being updated: it is back in a moment. */
const COMING_BACK = [502, 503, 504];

/** Whether it only waits: for a connection, a session, or a server that is being updated. */
export function waitsForConnection(failure: unknown): boolean {
  const { code, status } = asApiError(failure);
  return code === NETWORK_UNAVAILABLE || status === 401 || COMING_BACK.includes(status);
}

/** What `read` reads of a response's body, which can break off too, as when the phone goes to sleep. */
export async function wholeBody<T>(read: () => Promise<T>): Promise<T> {
  try {
    return await read();
  } catch {
    throw new ApiError(0, NETWORK_UNAVAILABLE);
  }
}
