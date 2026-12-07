# Meta simulator: install on its own server

The simulator pretends to be Meta for Hatch (see `claude-kit/knowledge/meta-simulator.md`). It runs on a server of its own, behind Caddy with automatic HTTPS. Hatch's staging server talks to it the way it talks to Meta.

It runs at `https://92-204-167-137.sslip.io`, on an Oracle Linux 9 server, as `ahmad-claude-hatch` with rootless Podman (no Docker, no sudo). Log in with `ssh -i claude-kit/ssh/keys/ahmad-claude-hatch_ed25519.pem ahmad-claude-hatch@92.204.167.137` (the key is git-ignored).

**The server is shared.** Our only job there is deploying and serving the simulator; other users run their own services and containers. Touch nothing outside `~/meta-simulator/` and the `meta-simulator` compose project: no system-wide prunes, no stopping or removing anything else. Rootless Podman only sees this user's own containers and images, and `start.sh` only works on those.

## What the server needs

- Docker with the Compose plugin, or rootless Podman with `podman-compose`; and `openssl`. `start.sh` uses Docker if it's there.
- Port 443 open to the internet. Caddy gets its certificate through 443 alone (TLS-ALPN), so a closed port 80 is fine (it is closed on the current server).
- With rootless Podman: unprivileged ports starting at 80 or lower (`/proc/sys/net/ipv4/ip_unprivileged_port_start`), and linger (`start.sh` turns it on).
- About 400 MB of memory.

If something already uses 443, drop the `caddy` service and point the existing proxy at the simulator on port 8090.

## Install or update

1. Copy the repo's `services/` and `infra/simulator/` folders to the server, keeping the layout. All of `services/`, because Maven wants every module of the parent POM present, even though only the simulator gets built. From the project root on my laptop (Git Bash), sending the files git knows about, committed or not, without `target/` folders or anything ignored:

   ```
   git ls-files --cached --others --exclude-standard services infra/simulator | tar -czf - -T - | ssh -i claude-kit/ssh/keys/ahmad-claude-hatch_ed25519.pem ahmad-claude-hatch@92.204.167.137 "rm -rf ~/meta-simulator/app && mkdir -p ~/meta-simulator/app && tar -xzf - -C ~/meta-simulator/app"
   ```
2. On the server, the first time, with the address it should answer on (`<ip with dashes>.sslip.io` works without a domain):

   ```
   bash ~/meta-simulator/app/infra/simulator/start.sh 92-204-167-137.sslip.io
   ```

   Later updates: copy again, then run `start.sh` with no argument. The build takes a few minutes, and a dropped SSH connection kills it halfway, so from the laptop run it detached and follow its log:

   ```
   ssh -i claude-kit/ssh/keys/ahmad-claude-hatch_ed25519.pem ahmad-claude-hatch@92.204.167.137 "nohup bash ~/meta-simulator/app/infra/simulator/start.sh > ~/meta-simulator/deploy.log 2>&1 < /dev/null &"
   ssh -i claude-kit/ssh/keys/ahmad-claude-hatch_ed25519.pem ahmad-claude-hatch@92.204.167.137 "tail -f ~/meta-simulator/deploy.log"
   ```

   A restart forgets which businesses subscribed Hatch and the phone's messages (both are kept in memory). After an update, connect the number again in Hatch's Settings, or nothing from the simulator reaches Hatch. Like Meta, the simulator fails a reply to a customer who hasn't written in the last 24 hours (error 131047), and after a restart that's every customer until they write again.
3. `start.sh` writes `~/meta-simulator/.env` the first time: `SITE_ADDRESS`, a generated `SIMULATOR_PASSWORD` and `SIMULATOR_APP_SECRET`, and `SIMULATOR_WEBHOOK_URL` (staging's `/webhooks/meta`). Later runs keep them.
4. Open `https://<address>` and sign in as `hatch` with `SIMULATOR_PASSWORD`.

## Point staging at it

In `~/hatch/.env` on the staging server (keep Meta's real values in a comment to switch back):

```
META_GRAPH_URL=https://<simulator address>
META_APP_SECRET=<the app secret shown on the simulator's page>
```

Then redeploy staging (`node infra/deploy.mjs`). To go back to Meta, restore both lines and redeploy. While staging uses the simulator, Meta's real webhooks fail the signature check: it's one or the other.

## Check it works

1. In Hatch's Settings, connect "Sunny Side Bakery" with the WABA ID, phone number ID and access token from the simulator's page. The simulator's page now shows it as subscribed.
2. On the simulator's pretend phone, send a message to Sunny Side Bakery. The delivery log shows `200`, the connector logs `Verified webhook: 1 messages, 0 statuses` and `Published message wamid…`, and inbox-service logs `Stored message wamid…`.
3. Open Hatch's Inbox (signed in to the workspace that connected the number). Within 5 seconds the chat shows up at the top of the list, with the message in it.
