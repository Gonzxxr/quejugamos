// Genera desktop/build/icon.png: cd desktop && npx electron ../tools/icon/render.cjs ../tools/icon/icon.html build/icon.png
const { app, BrowserWindow } = require('electron')
const fs = require('fs')
app.whenReady().then(async () => {
  const w = new BrowserWindow({ width: 1024, height: 1024, show: false, transparent: true, frame: false, webPreferences: { offscreen: true } })
  await w.loadFile(process.argv[process.argv.length - 2])
  await new Promise((r) => setTimeout(r, 800))
  const img = await w.webContents.capturePage({ x: 0, y: 0, width: 1024, height: 1024 })
  fs.writeFileSync(process.argv[process.argv.length - 1], img.resize({ width: 1024, height: 1024 }).toPNG())
  app.quit()
})
