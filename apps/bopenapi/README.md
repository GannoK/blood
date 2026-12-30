# bopenapi

Deterministic OpenAPI 3.0/3.1 binding generator for Blood. Emits
`<stem>.openapi.blood` (models), `<stem>.client.blood` (typed `http.Call`
client), and a sorted SHA-256 `bopenapi.manifest`.

## CLI

    bopenapi generate --out DIR [options] <file>
    bopenapi check    --out DIR [options] <file>
    bopenapi --help
    bopenapi --version

Options: `--namespace NS`, `--stem NAME`, `--types-only`, `--max-schemas N`
(default `32768`).

Exit codes: `0` ok, `1` drift detected by `check`, `2` usage, non-UTF-8
argument, I/O, schema diagnostic, or refused unsafe path.

## Safety

Decodes `argv` via `std.os.args_bytes()` and `cli.decode_words`, and rejects
empty paths, NUL/control bytes, invalid or keyword `--namespace` segments,
invalid or Windows-reserved `--stem` values, non-directory `--out`, input/output
collisions (by normalized path and `(dev, inode, inode_hi)`), and symlinks (via
`std.sys.Fs.lstat`) on the input, `--out`, output files, or `bopenapi.manifest`.
Writes are atomic via `std.sys.Fs.write_atomic`.
