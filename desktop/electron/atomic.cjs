'use strict'

const fs = require('node:fs')
const path = require('node:path')

/** Create a directory if it is missing. */
function ensureDir(dir, fsModule = fs) {
  fsModule.mkdirSync(dir, { recursive: true })
  return dir
}

/** Read JSON, returning [fallback] instead of throwing on a missing or corrupt file. */
function readJson(filePath, fallback = null, fsModule = fs) {
  try {
    return JSON.parse(fsModule.readFileSync(filePath, 'utf8'))
  } catch {
    return fallback
  }
}

/**
 * Write JSON so a crash mid-write cannot leave a truncated file: the content goes to a
 * sibling temp file first and is then renamed over the target, which is atomic on NTFS.
 */
function writeJsonAtomic(filePath, value, fsModule = fs) {
  const dir = path.dirname(filePath)
  ensureDir(dir, fsModule)
  const temp = `${filePath}.${process.pid}.${Date.now()}.tmp`
  fsModule.writeFileSync(temp, `${JSON.stringify(value, null, 2)}\n`, 'utf8')
  fsModule.renameSync(temp, filePath)
  return filePath
}

module.exports = { ensureDir, readJson, writeJsonAtomic }
