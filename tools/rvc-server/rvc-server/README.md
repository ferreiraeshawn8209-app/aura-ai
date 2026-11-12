# Aura RVC Singing Studio

The RVC converter is installed on this PC and runs as a local Windows service.
It converts a vocal with an existing RVC model; it does not train a model or
provide Aura's normal spoken assistant voice.

## Start and stop

Double-click `Start-RvcServer.cmd` to start the converter quietly. Double-click
`Stop-RvcServer.cmd` to stop it. Aura's Singing Studio connects to
`http://127.0.0.1:7865`. The converter is currently running on this PC.

## Add an authorized voice model

Copy an RVC `.pth` model into this folder:

`C:\Users\shawn\Desktop\T1000-main\tools\rvc-server\rvc-server\models`

If the model comes with a matching `.index` file, put it beside the `.pth` with
the same base filename. Then open Aura on this same PC, go to **Music & DJ →
Singing Studio**, and press **Refresh models**. The model archive supplied with
the server did not include a `.pth`, so the converter currently reports an
empty model list until one is added.

Use a model you created from your own recordings or have permission to use.
The first conversion downloads shared inference support files into the isolated
Python environment. This needs an internet connection once. CPU conversion can
take a few minutes, and the server handles one conversion at a time.

This listener is limited to the same PC (`127.0.0.1`); the Android phone cannot
connect to that loopback address. The phone would need a separately secured LAN
connection to use the PC converter.
