import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';
import { fileURLToPath } from 'node:url';

const check = fileURLToPath(new URL('./check-notes.mjs', import.meta.url));
const repo = 'https://github.com/kvxshenyjbetxn/gtnh-planner-mod';

for (const tag of ['1.0.0', '1.0.0-beta.1.preview.2-snapshot']) {
    test(`validate the chosen commit, including both files for ${tag}`, t => {
        const cwd = mkdtempSync(join(tmpdir(), 'planner-notes-'));
        t.after(() => rmSync(cwd, { recursive: true, force: true }));
        const git = (...args) => execFileSync('git', args, { cwd, encoding: 'utf8' }).trim();
        git('init', '-q');
        git('config', 'core.autocrlf', 'false');
        const dir = join(cwd, '.changelogs');
        mkdirSync(dir);
        const write = (suffix, text) => writeFileSync(join(dir, tag + suffix + '.md'), text);
        const commit = () => {
            git('add', '.changelogs');
            git('-c', 'user.name=Test', '-c', 'user.email=test@example.org',
                'commit', '-qm', 'Fixture', '--no-gpg-sign');
            return git('rev-parse', 'HEAD');
        };
        const run = (sha, expectedError) => {
            const result = spawnSync(process.execPath, [check, tag, sha], { cwd, encoding: 'utf8' });
            assert.equal(result.status, expectedError ? 1 : 0, result.stderr);
            if (expectedError) assert.match(result.stderr, expectedError);
        };
        const player = `Install gtnhplanner-${tag}.jar\n[Technical notes](${repo}/blob/${tag}/.changelogs/${tag}-technical.md)`;
        write('', player);
        const missing = commit();
        write('-technical', '# Technical notes\n<!-- draft -->');
        run(missing, /regular Markdown file/);
        run(commit(), /write the notes/);
        write('-technical', `Fixed the import. [Source](${repo}/blob/main/Import.java#L10)`);
        run(commit(), /full commit SHA/);
        write('-technical', `Fixed the import. [Source](${repo}/blob/${missing}/Import.java#L10)`);
        const ready = commit();
        run(ready);
        write('', player.replace('/blob/' + tag, '/blob/development'));
        run(commit(), /Technical notes/);
        write('', player.replace(tag, '{tag}'));
        run(commit(), /template placeholders/);
        write('', player.replace(tag, '0.1.0'));
        run(commit(), /runtime JAR/);
        run(ready);
        run(missing, /regular Markdown file/);
    });
}
