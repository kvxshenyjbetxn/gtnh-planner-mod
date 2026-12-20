// Validate committed files only. A local draft must never make a tag look ready.
import { execFileSync } from 'node:child_process';

const [tag, revision = 'HEAD'] = process.argv.slice(2);
if (!/^\d+\.\d+\.\d+(-[0-9A-Za-z-]+(\.[0-9A-Za-z-]+)*)?$/.test(tag)) {
    console.error('Usage: node tools/release/check-notes.mjs <version-tag> [commit]');
    process.exit(1);
}

const git = (...args) => execFileSync('git', args, { encoding: 'utf8' });
process.chdir(git('rev-parse', '--show-toplevel').trim());
const commit = git('rev-parse', '--verify', '--end-of-options', revision + '^{commit}').trim();
const player = `.changelogs/${tag}.md`;
const technical = `.changelogs/${tag}-technical.md`;
const link = `[Technical notes](https://github.com/kvxshenyjbetxn/gtnh-planner-mod/blob/${tag}/${technical})`;

function fail(file, reason) {
    console.error(`${file} at ${commit}: ${reason}`);
    process.exitCode = 1;
}

for (const file of [player, technical]) {
    if (!/^100(644|755) blob /.test(git('ls-tree', commit, '--', file))) {
        fail(file, 'commit a regular Markdown file before tagging');
        continue;
    }
    const text = git('show', `${commit}:${file}`).replace(/<!--[\s\S]*?(?:-->|$)/g, '').trim();
    const prose = text.replace(/^\s*#.*$/gm, '').trim();
    if (!prose || /^(TODO|TBD|FIXME)\b/i.test(prose)) {
        fail(file, 'write the notes before tagging');
    } else if (/\{(?:tag|Release name[^}]*|Feature name|What [^}]*|Describe [^}]*)\}/.test(text)) {
        fail(file, 'replace the remaining template placeholders');
    } else if (file === technical) {
        if (!/\/blob\/[0-9a-f]{40}\/.+#L\d+/.test(text)) fail(file, 'link to source lines at a full commit SHA');
    } else {
        if (!text.includes(`gtnhplanner-${tag}.jar`)) fail(file, 'name the runtime JAR for this tag');
        if (!text.includes(link)) fail(file, `include ${link}`);
    }
}
