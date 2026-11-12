# Aura RVC Singing Studio

Use the managed Windows runtime in `tools/rvc-server/rvc-server`. The top-level
`rvc-server` folder is an older duplicate; its Python environment does not have
the RVC packages installed, so do not start `rvc-server/server.py` directly.

## Start the converter

Double-click `tools/rvc-server/rvc-server/Start-RvcServer.cmd`. It starts the
local server in the background and checks that Aura can reach it at
`http://127.0.0.1:7865`. To stop it, double-click
`tools/rvc-server/rvc-server/Stop-RvcServer.cmd`.

## Add a voice model

Put a trusted RVC `.pth` model in:

`tools/rvc-server/rvc-server/models`

Put its matching `.index` file in the same folder, if the model has one. The
ZIP does not include a voice model. Use only models you created or have
permission to use.

## Use it in Aura

Open Aura on the same PC, go to **Music & DJ → Singing Studio**, and press
**Test connection**. Choose a model, select a dry vocal, then convert it. The
server currently handles vocal conversion; it does not provide Aura's regular
spoken voice or train a new model.

For installation details and runtime notes, see
[`tools/rvc-server/README.md`](../tools/rvc-server/README.md).
