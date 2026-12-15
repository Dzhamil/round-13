import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { createHash } from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
const [destination, previousReceipt, previousLocationsHash] = process.argv.slice(2);
assert(destination && previousReceipt && /^[a-f0-9]{64}$/.test(previousLocationsHash),
    "Usage: node ops/diagnostics/prepare.mjs <private-output-dir> <previous-receipt.json> <previous-locations-sha256>");
const git = (...args) => execFileSync("git", args, { cwd: root, encoding: "utf8" }).trim();
assert.equal(git("diff", "--name-only", "HEAD"), "", "Commit tracked changes before building a release");
const commit = git("rev-parse", "HEAD");
const short = commit.slice(0, 12);
const createdAt = new Date().toISOString();
const release = `${createdAt.slice(0, 10).replaceAll("-", "")}-${commit.slice(0, 8)}`;
const stage = path.resolve(destination, release);
const previous = JSON.parse(fs.readFileSync(previousReceipt, "utf8"));
assert(!fs.existsSync(stage), "Release directory already exists");
fs.mkdirSync(stage, { recursive: true, mode: 0o700 });
const hash = file => createHash("sha256").update(fs.readFileSync(file)).digest("hex");
const files = directory => fs.readdirSync(directory, { withFileTypes: true }).sort((a, b) => a.name.localeCompare(b.name))
    .flatMap(entry => entry.isDirectory() ? files(path.join(directory, entry.name)) : [path.join(directory, entry.name)]);
const dist = path.join(root, "frontend/dist");
assert(files(dist).some(file => file.endsWith(".js") && fs.readFileSync(file, "utf8").includes(short)),
    "Frontend must be rebuilt from the committed release");
const jars = fs.readdirSync(path.join(root, "target")).filter(file => file.endsWith(".jar"));
assert.equal(jars.length, 1, "Expected one packaged backend jar");
fs.copyFileSync(path.join(root, "target", jars[0]), path.join(stage, "app.jar"));
for (const file of files(dist)) {
    const relative = path.relative(dist, file);
    const target = path.join(stage, file.endsWith(".map") ? "frontend-sourcemaps" : "frontend", relative);
    fs.mkdirSync(path.dirname(target), { recursive: true });
    fs.copyFileSync(file, target);
}
assert(fs.existsSync(path.join(stage, "frontend-sourcemaps")), "Missing private source maps");
fs.cpSync(path.join(root, "ops/diagnostics"), path.join(stage, "ops/diagnostics"), { recursive: true });
execFileSync("git", ["archive", "--format=tar.gz", `--output=${path.join(stage, "source.tar.gz")}`, "HEAD"], { cwd: root });
const receipt = {
    release, commit, branch: git("branch", "--show-current"), createdAt,
    previousRelease: previous.release, previousBackendSha256: previous.backendSha256,
    previousLocationsSha256: previousLocationsHash,
    backendSha256: hash(path.join(stage, "app.jar")), indexSha256: hash(path.join(stage, "frontend/index.html")),
    sourceArchiveSha256: hash(path.join(stage, "source.tar.gz")), migrationsChanged: true,
};
fs.writeFileSync(path.join(stage, "release.json"), JSON.stringify(receipt, null, 2) + "\n");
fs.writeFileSync(path.join(stage, "SHA256SUMS"), files(stage)
    .map(file => `${hash(file)}  ${path.relative(stage, file)}`).join("\n") + "\n");
execFileSync("tar", ["-czf", `${stage}.tar.gz`, "-C", stage, "."]);
console.log(JSON.stringify({ release, stage, archive: `${stage}.tar.gz`, receipt }, null, 2));
