import type { ParseKeys } from 'i18next';
import { asApiError, NETWORK_UNAVAILABLE } from './apiClient';
import { errorMessage, fieldErrorMessageKey, type ErrorMessage } from './errorMessages';

/** Field → i18n key of its error message. */
export type FieldMessages<F extends string> = Partial<Record<F, ParseKeys>>;

/** «required» on a choice reads «Выберите вариант», not «Заполните это поле». */
export function fieldMessageKey(code: string, isChoice = false): ParseKeys {
  return isChoice && code === 'required'
    ? 'errors.field.choiceRequired'
    : fieldErrorMessageKey(code);
}

/**
 * Splits a failed save into messages for the form's own fields and, when none of them applies, a
 * message for the whole form.
 */
export function failureMessages<F extends string>(
  error: unknown,
  fields: readonly F[],
  choiceFields: readonly F[] = [],
): { fieldMessages: FieldMessages<F>; formMessage: ErrorMessage | undefined } {
  const apiError = asApiError(error);
  const fieldMessages: FieldMessages<F> = {};
  for (const { field, code } of apiError.fieldErrors) {
    const known = fields.find((f) => f === field);
    if (known !== undefined) {
      fieldMessages[known] = fieldMessageKey(code, choiceFields.includes(known));
    }
  }
  return {
    fieldMessages,
    formMessage: Object.keys(fieldMessages).length === 0 ? errorMessage(apiError) : undefined,
  };
}

/**
 * `failureMessages` of a failed upload, which has no offline copy: `needsInternet` is what the form
 * says when there is no connection.
 */
export function uploadFailureMessages<F extends string>(
  error: unknown,
  fields: readonly F[],
  needsInternet: ParseKeys,
): { fieldMessages: FieldMessages<F>; formMessage: ErrorMessage | undefined } {
  if (asApiError(error).code === NETWORK_UNAVAILABLE) {
    return { fieldMessages: {}, formMessage: { key: needsInternet, values: {} } };
  }
  return failureMessages(error, fields);
}
