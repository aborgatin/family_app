import type { ParseKeys } from 'i18next';
import { formatFileSize } from '@/shared/numbers';
import type { ApiError } from './apiClient';

type MessageKey = ParseKeys;

/**
 * API error code → i18n key (I3). Add a line here when the API gets a new code the user may see.
 * Anything not listed shows `errors.generic`.
 */
const ERROR_KEYS: Readonly<Record<string, MessageKey>> = {
  'network.unavailable': 'errors.networkUnavailable',
  'auth.required': 'errors.authRequired',
  'auth.csrf_invalid': 'errors.authCsrfInvalid',
  'auth.bootstrap_closed': 'errors.authBootstrapClosed',
  'auth.invalid_credentials': 'errors.authInvalidCredentials',
  'auth.too_many_attempts': 'errors.authTooManyAttempts',
  'password_reset.not_found': 'errors.passwordResetNotFound',
  'password_reset.expired': 'errors.passwordResetExpired',
  'password_reset.used': 'errors.passwordResetUsed',
  'child_field.value_type_immutable': 'errors.childFieldValueTypeImmutable',
  'invite.not_found': 'errors.inviteNotFound',
  'assistant_client.not_found': 'errors.assistantClientNotFound',
  'invite.expired': 'errors.inviteExpired',
  'invite.used': 'errors.inviteUsed',
  'invite.revoked': 'errors.inviteRevoked',
  'member.email_taken': 'errors.memberEmailTaken',
  'medicine.duplicate': 'errors.medicineDuplicate',
  'document.too_large': 'errors.documentTooLarge',
  'document.unsupported_type': 'errors.documentUnsupportedType',
  'document.file_missing': 'errors.documentFileMissing',
  'document.event_has_document': 'errors.documentEventHasDocument',
  'recipe.not_found': 'errors.recipeNotFound',
  'link.picture_not_found': 'errors.linkPictureNotFound',
  'folder.not_found': 'errors.folderNotFound',
  'link.not_found': 'errors.linkNotFound',
  'link.source_unknown': 'errors.linkSourceUnknown',
  'link.video_not_found': 'errors.linkVideoNotFound',
  'link.video_too_large': 'errors.linkVideoTooLarge',
  'link.video_unsupported': 'errors.linkVideoUnsupported',
  'link.video_exists': 'errors.linkVideoExists',
  'link.downloads_off': 'errors.linkDownloadsOff',
  'link.video_busy': 'errors.linkVideoBusy',
  'recipe.cover_not_found': 'errors.recipeCoverNotFound',
  'recipe.cover_too_large': 'errors.recipeCoverTooLarge',
  'recipe.cover_unsupported_type': 'errors.recipeCoverUnsupportedType',
  'validation.failed': 'errors.validationFailed',
};

/** Field error code (inside `validation.failed`) → i18n key. */
const FIELD_ERROR_KEYS: Readonly<Record<string, MessageKey>> = {
  required: 'errors.field.required',
  'email.invalid': 'errors.field.emailInvalid',
  'password.too_short': 'errors.field.passwordTooShort',
  too_long: 'errors.field.tooLong',
  'value.invalid': 'errors.field.valueInvalid',
  'color.invalid': 'errors.field.colorInvalid',
  'avatar.invalid': 'errors.field.avatarInvalid',
  'address.invalid': 'errors.field.addressInvalid',
};

export function errorMessageKey(code: string): MessageKey {
  return ERROR_KEYS[code] ?? 'errors.generic';
}

export function fieldErrorMessageKey(code: string): MessageKey {
  return FIELD_ERROR_KEYS[code] ?? 'errors.field.invalid';
}

/** An i18n key plus the values it interpolates; show it with `t(message.key, message.values)`. */
export interface ErrorMessage {
  key: MessageKey;
  values: { count?: number; size?: string };
}

/**
 * The message for an error, including values taken from its params, e.g. how many minutes to wait
 * after `auth.too_many_attempts`. Codes without params get `errorMessageKey(code)`.
 */
export function errorMessage(error: ApiError): ErrorMessage {
  const key = errorMessageKey(error.code);
  if (error.code === 'auth.too_many_attempts') {
    const seconds = error.params.retryAfterSeconds;
    if (typeof seconds === 'number' && seconds > 0) {
      return { key, values: { count: Math.ceil(seconds / 60) } };
    }
    return { key: 'errors.authTooManyAttemptsNoWait', values: {} };
  }
  if (error.code === 'link.video_too_large') {
    const { maxBytes } = error.params;
    return { key, values: { size: typeof maxBytes === 'number' ? formatFileSize(maxBytes) : '' } };
  }
  return { key, values: {} };
}
