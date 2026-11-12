# Aura local RVC Singing Studio

This folder contains the small local voice-conversion server supplied for Aura's web app.

## Installed on this PC

- Python 3.10.11 is installed for the current Windows user under `%LOCALAPPDATA%\AuraRVC\Python310`. It was installed without changing the system `PATH`.
- This legacy RVC dependency requires Python 3.10; that Python release line is past security support, so keep this isolated converter loopback-only and plan to replace the stack when its RVC package supports a maintained Python version.
- Server packages live in `rvc-server\.venv310`; they do not change another Python installation.
- PyTorch is installed in CPU-only mode. The launcher limits common CPU math libraries to two threads.
- The API listens only on `127.0.0.1:7865` and allows browser requests from localhost pages.
- Fairseq's optional C++ extensions are omitted because this server is for inference, so no system compiler was added.

## Start and stop

Double-click `rvc-server\Start-RvcServer.cmd`. It starts quietly in the background and checks that the local API responds. To stop that server, double-click `rvc-server\Stop-RvcServer.cmd`.

Logs are saved beside `server.py` as `rvc-server.log` and `rvc-server-error.log`.

## Add a voice model

The supplied ZIP does not include a voice model. This server converts audio with an existing RVC `.pth` model; it does not train or clone a new model. Put a model you created from your own recordings, or have permission to use, in `rvc-server\models`. Only use model files from sources you trust.

The first conversion also downloads RVC's shared HuBERT/RMVPE support files from Hugging Face into the isolated Python environment. This happens on first conversion, not during **Test connection**, and needs internet once.

Then open Aura on this same PC, choose **Music & DJ → Singing Studio**, and press **Test connection**. Pick the model, choose a dry vocal file under 150 MB, adjust pitch or model detail if needed, and convert. The converted WAV can be played in Aura and saved from the result card.

CPU conversion can be slow, especially for longer vocals. The server handles one conversion at a time.
