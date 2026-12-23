// Files kept on this device: the Documents a Member has opened, and every Recipe's cover.
/** The largest file the server takes, a Document or a photo for a cover: 20 MB. Checked first here. */
export const UPLOAD_MAX_SIZE = 20 * 1024 * 1024;

export { clearKeptFiles, openedDocuments, recipeCovers } from './keptFiles';
