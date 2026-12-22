-- Clé publique du téléphone, donnée à l'appairage : elle vérifie ses déverrouillages (HACK).
-- NULL pour un PC, et pour un téléphone appairé avant : il doit l'être à nouveau.
ALTER TABLE devices ADD COLUMN unlock_key TEXT;
