/**
 * Les tailles et durées partagées par le catalogue, la vérification des paramètres,
 * l'API et le hub des agents. Une limite se change ici, et seulement ici.
 */

const SECOND = 1000
const KB = 1024
const MB = 1024 * KB

/** Un fichier envoyé du téléphone vers le PC (drop_file), une fois décodé. */
const FILE_BYTES_MAX = 25 * MB
/** Le même avec un agent d'avant 1.3.0, qui l'envoie en base64. Depuis, 1 Go (Limits.cs), sans passer par la mémoire. */
const DOWNLOAD_BYTES_MAX = 100 * MB
/** Le même en base64 : 4 caractères pour 3 octets. */
const FILE_BASE64_MAX = Math.ceil(FILE_BYTES_MAX / 3) * 4
/** Place laissée autour d'un fichier en base64 pour le reste du message JSON. */
const ENVELOPE_BYTES = MB
/** Une requête de l'application ou un message d'agent : un fichier complet et son enveloppe. */
const MESSAGE_BYTES_MAX = FILE_BASE64_MAX + ENVELOPE_BYTES
/** Un message d'agent : un fichier de file_get en base64 et son enveloppe. */
const AGENT_MESSAGE_BYTES_MAX = Math.ceil(DOWNLOAD_BYTES_MAX / 3) * 4 + ENVELOPE_BYTES

/** Résultats gardés en mémoire (fichiers, captures, shell), tous appareils confondus : les plus anciens partent d'abord. */
const VOLATILE_BYTES_MAX = 200 * MB

/** La sortie d'une commande en cours, stdout et stderr chacun : l'agent n'envoie que la fin (ShellCommand.cs). */
const LIVE_CHARS_MAX = 20_000

/** Commandes d'une application : d'un coup, puis par seconde (l'écoute du micro en envoie environ 2). */
const COMMANDS_BURST = 60
const COMMANDS_PER_SECOND = 3

/** Texte envoyé dans le presse-papiers du PC. */
const CLIPBOARD_CHARS_MAX = 100_000
/** Un message de SEC_CHAT une fois scellé : 2000 caractères, 3 octets chacun au plus, en base64. */
const CIPHER_SEALED_MAX = 8100
/** Un chemin relatif au dossier de l'utilisateur (MAX_PATH long de Windows, largement). */
const PATH_CHARS_MAX = 1024
/** Un nom de programme, tel que « chrome.exe ». */
const PROCESS_NAME_CHARS_MAX = 260

module.exports = {
  SECOND, KB, MB,
  FILE_BYTES_MAX, FILE_BASE64_MAX, MESSAGE_BYTES_MAX,
  DOWNLOAD_BYTES_MAX, AGENT_MESSAGE_BYTES_MAX,
  VOLATILE_BYTES_MAX, LIVE_CHARS_MAX, COMMANDS_BURST, COMMANDS_PER_SECOND,
  CLIPBOARD_CHARS_MAX, CIPHER_SEALED_MAX, PATH_CHARS_MAX, PROCESS_NAME_CHARS_MAX,
}
