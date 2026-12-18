/** Fabrique une fausse capture d'écran : un petit PNG en niveaux de gris. */
const zlib = require('node:zlib')

function chunk(type, data) {
  const body = Buffer.concat([Buffer.from(type), data])
  const size = Buffer.alloc(4)
  const crc = Buffer.alloc(4)
  size.writeUInt32BE(data.length)
  crc.writeUInt32BE(zlib.crc32(body))
  return Buffer.concat([size, body, crc])
}

/** @returns {string} le PNG, encodé en Base64 */
function fakeScreen(width = 320, height = 180) {
  const rows = Buffer.alloc((width + 1) * height, 0)
  const rect = (x, y, w, h, gray) => {
    for (let row = y; row < Math.min(y + h, height); row++) {
      rows.fill(gray, row * (width + 1) + 1 + x, row * (width + 1) + 1 + Math.min(x + w, width))
    }
  }
  const between = (min, max) => min + Math.floor(Math.random() * (max - min))

  rect(0, 0, width, height, 46)
  for (let i = 0; i < 3; i++) {
    const [x, y, w, h] = [between(8, 130), between(8, 60), between(110, 170), between(70, 95)]
    rect(x, y, w, h, 20)
    rect(x + 1, y + 1, w - 2, 9, 225)
    rect(x + 1, y + 11, w - 2, h - 12, 70)
    for (let line = y + 18; line < y + h - 8; line += 7) rect(x + 8, line, between(20, w - 20), 3, 170)
  }
  rect(0, height - 14, width, 14, 12)
  for (let i = 0; i < 6; i++) rect(6 + i * 14, height - 11, 8, 8, i === 0 ? 240 : 120)

  const header = Buffer.alloc(13)
  header.writeUInt32BE(width, 0)
  header.writeUInt32BE(height, 4)
  header.set([8, 0, 0, 0, 0], 8) // 8 bits, niveaux de gris
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', header), chunk('IDAT', zlib.deflateSync(rows)), chunk('IEND', Buffer.alloc(0)),
  ]).toString('base64')
}

module.exports = { fakeScreen }
