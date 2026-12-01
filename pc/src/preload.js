'use strict';
const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('sv', {
  state: () => ipcRenderer.invoke('state'),
  connect: () => ipcRenderer.invoke('connect'),
  disconnect: () => ipcRenderer.invoke('disconnect'),
  setMode: m => ipcRenderer.invoke('setMode', m),
  select: id => ipcRenderer.invoke('select', id),
  addAuto: () => ipcRenderer.invoke('addAuto'),
  addText: t => ipcRenderer.invoke('addText', t),
  addFiles: () => ipcRenderer.invoke('addFiles'),
  remove: id => ipcRenderer.invoke('remove', id),
  setAuto: v => ipcRenderer.invoke('setAuto', v),
  checkUpdate: () => ipcRenderer.invoke('checkUpdate'),
  installUpdate: u => ipcRenderer.invoke('installUpdate', u),
  uninstall: () => ipcRenderer.invoke('uninstall'),
  win: a => ipcRenderer.invoke('win', a),
  open: u => ipcRenderer.invoke('open', u),
  on: (ch, fn) => ipcRenderer.on(ch, (_e, d) => fn(d)),
});
