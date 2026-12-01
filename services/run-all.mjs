// Starts every Hatch service from its built jar, prefixes each log line with the service name, and stops them all on Ctrl+C.
// Build first: ./mvnw package -DskipTests. Extra JVM flags go in the JAVA_TOOL_OPTIONS environment variable.

import { spawn } from 'node:child_process';
import { existsSync, mkdirSync } from 'node:fs';
import { join } from 'node:path';

const SERVICES = ['gateway', 'platform-service', 'whatsapp-connector', 'flow-engine', 'inbox-service'];

// On Windows, Java NIO creates an internal socket file in the Temp folder, and on some machines that fails with "Unable to establish loopback connection". A folder under target/ avoids it.
const SOCKET_FOLDER = join(import.meta.dirname, 'target', 'sockets');
mkdirSync(SOCKET_FOLDER, { recursive: true });

const children = SERVICES.map(startService);
process.on('SIGINT', stopAll);
process.on('SIGTERM', stopAll);

function startService(name) {
    const jar = join(import.meta.dirname, name, 'target', `${name}-0.0.1-SNAPSHOT.jar`);
    if (!existsSync(jar)) throw new Error(`No jar for ${name} at ${jar}. Run ./mvnw package -DskipTests first.`);
    const child = spawn('java', [`-Djdk.net.unixdomain.tmpdir=${SOCKET_FOLDER}`, '-jar', jar], { stdio: ['ignore', 'pipe', 'pipe'] });
    child.stdout.on('data', (chunk) => printWithName(name, chunk));
    child.stderr.on('data', (chunk) => printWithName(name, chunk));
    child.on('exit', (code) => printWithName(name, `stopped (exit code ${code})`));
    return child;
}

function printWithName(name, chunk) {
    const lines = chunk.toString().trimEnd().split('\n');
    for (const line of lines) process.stdout.write(`[${name}] ${line}\n`);
}

function stopAll() {
    for (const child of children) child.kill();
    process.exit(0);
}
