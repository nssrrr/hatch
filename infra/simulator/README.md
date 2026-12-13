# Meta simulator: install on the staging server

The simulator pretends to be Meta for Hatch (see `claude-kit/knowledge/meta-simulator.md`). It runs on the staging server next to Hatch, at `https://sim.62-83-135-66.sslip.io`.

- **Its own compose project** (`meta-simulator`), with its own copy of the code in `~/meta-simulator/app` and its own `.env`. Hatch deploys never restart it, so its in-memory subscriptions and chats survive them.
- **No ports of its own.** Staging's Caddy serves `sim.<staging address>` and forwards to it over the `hatch-simulator` network, which staging's compose creates. Only Caddy joins that network from Hatch's side, so the simulator can't reach Hatch's database or RabbitMQ.
- **Hatch still reaches it the way it reaches Meta:** the connector calls `https://sim.62-83-135-66.sslip.io`, and the simulator sends its webhooks to `https://62-83-135-66.sslip.io/webhooks/meta`. Both go out through public HTTPS addresses.

Until 2026-12-10 it ran on a shared server of its own (`92.204.167.137`). Another user's service took that server's ports 80 and 443, so it moved here (decisions.md, 2026-12-10).

## Install or update

Deploy Hatch first (`node infra/deploy.mjs`): its compose creates the `hatch-simulator` network. Then, from the project root on the laptop (Git Bash):

1. Copy the repo's `services/` and `infra/simulator/` folders over, keeping the layout. It needs all of `services/`, because Maven wants every module of the parent POM present, even though only the simulator gets built. This sends the files git knows about, committed or not, without `target/` folders or anything ignored. The `while` drops files deleted but not committed yet, which `git ls-files --cached` still lists and tar would stop on:

   ```
   git ls-files --cached --others --exclude-standard services infra/simulator | while read -r f; do [ -e "$f" ] && echo "$f"; done | tar -czf - -T - | ssh -i claude-kit/ssh/keys/claude_ed25519.pem claude@62.83.135.66 "rm -rf ~/meta-simulator/app && mkdir -p ~/meta-simulator/app && tar -xzf - -C ~/meta-simulator/app"
   ```

2. Build and start it. Run it detached and follow its log, because a dropped SSH connection would kill the build halfway:

   ```
   ssh -i claude-kit/ssh/keys/claude_ed25519.pem claude@62.83.135.66 "nohup bash ~/meta-simulator/app/infra/simulator/start.sh > ~/meta-simulator/deploy.log 2>&1 < /dev/null &"
   ssh -i claude-kit/ssh/keys/claude_ed25519.pem claude@62.83.135.66 "tail -f ~/meta-simulator/deploy.log"
   ```

3. The first run writes `~/meta-simulator/.env`: a generated `SIMULATOR_PASSWORD` and `SIMULATOR_APP_SECRET`, and `SIMULATOR_WEBHOOK_URL` (staging's `/webhooks/meta`). Later runs keep them.
4. Open `https://sim.62-83-135-66.sslip.io` and sign in as `hatch` with `SIMULATOR_PASSWORD`.

A restart forgets which businesses subscribed Hatch and the phone's messages, because both are kept in memory. After an update, connect the number again in Hatch's Settings, or nothing from the simulator reaches Hatch. Like Meta, the simulator fails a reply to a customer who hasn't written in the last 24 hours (error 131047). After a restart, that's every customer until they write again.

## Point staging at it

In `~/hatch/.env` on the staging server (keep Meta's real values in a comment, to switch back):

```
META_GRAPH_URL=https://sim.62-83-135-66.sslip.io
META_APP_SECRET=<SIMULATOR_APP_SECRET from ~/meta-simulator/.env, also shown on the simulator's page>
```

Then redeploy staging (`node infra/deploy.mjs`). To go back to Meta, restore both lines and redeploy. While staging uses the simulator, Meta's real webhooks fail the signature check: it's one or the other.

## Check it works

1. In Hatch's Settings, connect "Sunny Side Bakery" with the WABA ID, phone number ID and access token from the simulator's page. The simulator's page now shows it as subscribed.
2. On the simulator's pretend phone, send a message to Sunny Side Bakery. In the logs:
   - the simulator's delivery log shows `200`
   - the connector logs `Verified webhook: 1 messages, 0 statuses` and `Published message wamid…`
   - inbox-service logs `Stored message wamid…`
3. Open Hatch's Inbox, signed in to the workspace that connected the number. Within a few seconds the chat shows up at the top of the list, with the message in it.
4. On Hatch's Templates page, Sync now brings in the bakery's five templates.
