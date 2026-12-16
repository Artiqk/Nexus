/**
 * Les tailles et durées partagées par le catalogue, la vérification des paramètres,
 * l'API et le hub des agents. Une limite se change ici, et seulement ici.
 */

const SECOND = 1000
const KB = 1024
const MB = 1024 * KB

/** Un fichier qui traverse le serveur (TRANSFER, dans un sens ou dans l'autre), une fois décodé. */
const FILE_BYTES_MAX = 25 * MB
/** Le même en base64 : 4 caractères pour 3 octets. */
const FILE_BASE64_MAX = Math.ceil(FILE_BYTES_MAX / 3) * 4
/** Place laissée autour d'un fichier en base64 pour le reste du message JSON. */
const ENVELOPE_BYTES = MB
/** Une requête de l'application ou un message d'agent : un fichier complet et son enveloppe. */
const MESSAGE_BYTES_MAX = FILE_BASE64_MAX + ENVELOPE_BYTES

/** Texte envoyé dans le presse-papiers du PC. */
const CLIPBOARD_CHARS_MAX = 100_000
/** Un chemin relatif au dossier de l'utilisateur (MAX_PATH long de Windows, largement). */
const PATH_CHARS_MAX = 1024
/** Un nom de programme, tel que « chrome.exe ». */
const PROCESS_NAME_CHARS_MAX = 260

module.exports = {
  SECOND, KB, MB,
  FILE_BYTES_MAX, FILE_BASE64_MAX, MESSAGE_BYTES_MAX,
  CLIPBOARD_CHARS_MAX, PATH_CHARS_MAX, PROCESS_NAME_CHARS_MAX,
}
