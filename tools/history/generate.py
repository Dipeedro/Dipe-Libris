#!/usr/bin/env python3
"""Gera o pacote histórico embutido do Libris (assets/history).

Fonte de verdade dupla, sem invenção:
- o git local (commits alcançáveis de --ref, arquivos, diffs textuais);
- tools/history/curated.json (changelog público aprovado de 11 versões /
  113 itens, análise e papel dos 145 commits originais, prestação de
  contas dos pushes e registros de builds conhecidos);
- tools/history/releases.json (versões públicas posteriores à curadoria);
- version.properties (fonte única da versão pública atual).

Commits posteriores citados por uma versão em releases.json recebem essa
versão pública; os demais entram como "não catalogado", sem análise
inventada. A última versão de releases.json deve coincidir exatamente
com version.properties. Builds oficiais rodam este script no CI antes de
compilar, então o pacote acompanha o commit do build; os assets
versionados no repo são a linha de base dos 145 commits.

Falha (exit != 0) se: a curadoria divergir de 11/113, releases.json não
estiver em ordem semântica crescente, a versão atual divergir de
version.properties, algum commit citado não estiver alcançável, a ordem
dos 145 originais mudar, ou a varredura de segredos encontrar padrão
proibido.
"""
import argparse
import gzip
import json
import re
import subprocess
import sys
from pathlib import Path

# Padrões montados por concatenação para o próprio diff deste arquivo não
# disparar a varredura quando o pacote for regenerado incluindo-o.
SECRET_PATTERNS = [
    ("google-api-key", re.compile("AI" + "za[0-9A-Za-z_\\-]{20,}")),
    ("github-token", re.compile("gh" + "[pousr]_[0-9A-Za-z]{20,}")),
    ("github-pat", re.compile("github" + "_pat_[0-9A-Za-z_]{20,}")),
    ("aws-access-key", re.compile("AK" + "IA[0-9A-Z]{16}")),
    ("slack-token", re.compile("xox" + "[baprs]-[0-9A-Za-z\\-]{10,}")),
    ("private-key", re.compile("-----BEGIN [A-Z ]*PRIVATE" + " KEY-----")),
]
# Só nomes em estilo de variável de ambiente (CAIXA_ALTA com segmento
# sensível) ou os campos de senha do Gradle. Variáveis Kotlin como
# coverTokens/allTokens são design tokens, não credenciais.
ASSIGNMENT = re.compile(
    r"\b([A-Z][A-Z0-9_]*(?:SECRET|TOKEN|PASSWORD|API_KEY|PRIVATE_KEY)[A-Z0-9_]*"
    r"|storePassword|keyPassword)\s*[:=]\s*(['\"]?)([^\s'\"]+)\2"
)
PLACEHOLDER_HINTS = ("example", "placeholder", "your_", "your-", "xxx", "${", "$", "null", "none", "redacted", "<")


def git(repo: Path, *args: str, check: bool = True) -> bytes:
    result = subprocess.run(
        ["git", "-C", str(repo), *args], capture_output=True, check=False
    )
    if check and result.returncode != 0:
        raise SystemExit(
            f"git {' '.join(args)} falhou: {result.stderr.decode('utf-8', 'replace')}"
        )
    return result.stdout


def scan_secrets(label: str, text: str) -> list[str]:
    hits = []
    for name, pattern in SECRET_PATTERNS:
        if pattern.search(text):
            hits.append(f"{label}: padrão {name}")
    for match in ASSIGNMENT.finditer(text):
        quoted = match.group(2)
        value = match.group(3).strip().strip(",;)")
        lowered = value.lower()
        if len(value) < 8 or any(hint in lowered for hint in PLACEHOLDER_HINTS):
            continue
        # Referências (System.getenv, BuildConfig, secrets do CI) e
        # identificadores sem aspas não são valores literais.
        if "secrets." in lowered or value.isupper():
            continue
        if not quoted and re.fullmatch(r"[A-Za-z_][A-Za-z0-9_.()]*", value):
            continue
        if value.startswith(("System.", "BuildConfig.", "env.", "getenv")):
            continue
        hits.append(f"{label}: atribuição suspeita em {match.group(1)}")
    # Diff de .env real (não .env.example) nunca entra no pacote.
    for line in text.splitlines():
        if line.startswith("diff --git ") and re.search(r"(^|/)\.env($|\s)", line):
            hits.append(f"{label}: diff de arquivo .env")
    return hits


def parse_name_status(raw: bytes) -> list[dict]:
    parts = raw.decode("utf-8", "surrogateescape").split("\0")
    files = []
    i = 0
    while i < len(parts):
        status = parts[i].strip()
        i += 1
        if not status:
            continue
        code = status[0]
        if code in ("R", "C"):
            old_path, path = parts[i], parts[i + 1]
            i += 2
            files.append({"status": code, "path": path, "old_path": old_path})
        else:
            files.append({"status": code, "path": parts[i], "old_path": None})
            i += 1
    return files


def parse_numstat(raw: bytes) -> dict[str, tuple[int | None, int | None]]:
    stats: dict[str, tuple[int | None, int | None]] = {}
    for entry in raw.decode("utf-8", "surrogateescape").split("\0"):
        if not entry.strip():
            continue
        fields = entry.split("\t")
        if len(fields) < 3:
            continue
        additions, deletions = fields[0], fields[1]
        # Renames em -z: "add\tdel\t" seguido de old e new em entradas próprias;
        # o caminho final é o último campo não vazio do registro composto.
        path = fields[-1]
        stats[path] = (
            None if additions == "-" else int(additions),
            None if deletions == "-" else int(deletions),
        )
    return stats


def commit_files(repo: Path, commit: str, parents: list[str]) -> list[dict]:
    if parents:
        name_status = git(
            repo, "diff", "--find-renames", "--name-status", "-z", parents[0], commit
        )
        numstat = git(
            repo, "diff", "--find-renames", "--numstat", "-z", parents[0], commit
        )
    else:
        name_status = git(
            repo, "diff-tree", "--root", "--no-commit-id", "-r", "-M",
            "--name-status", "-z", commit,
        )
        numstat = git(
            repo, "diff-tree", "--root", "--no-commit-id", "-r", "-M",
            "--numstat", "-z", commit,
        )
    files = parse_name_status(name_status)
    stats = parse_numstat(numstat)
    for entry in files:
        additions, deletions = stats.get(entry["path"], (0, 0))
        entry["additions"] = additions or 0
        entry["deletions"] = deletions or 0
        entry["binary"] = additions is None or deletions is None
    return files


def commit_patch(repo: Path, commit: str, parents: list[str]) -> bytes:
    if parents:
        patch = git(repo, "diff", "--find-renames", parents[0], commit)
    else:
        patch = git(
            repo, "diff-tree", "--root", "--no-commit-id", "-r", "-M", "-p", commit
        )
    if patch and not patch.endswith(b"\n"):
        patch += b"\n"
    return patch


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", default=".")
    parser.add_argument("--ref", default="HEAD")
    parser.add_argument("--curated", default="tools/history/curated.json")
    parser.add_argument("--releases", default="tools/history/releases.json")
    parser.add_argument("--version-properties", default="version.properties")
    parser.add_argument("--out", default="app/src/main/assets/history")
    parser.add_argument(
        "--generated-at",
        default=None,
        help="timestamp UTC ISO; padrão: data do commit-fonte (determinístico)",
    )
    args = parser.parse_args()

    repo = Path(args.repo).resolve()
    curated = json.loads(Path(args.curated).read_text(encoding="utf-8"))
    releases = json.loads(Path(args.releases).read_text(encoding="utf-8"))
    version_properties = {}
    for line in Path(args.version_properties).read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            version_properties[key.strip()] = value.strip()
    current_version = version_properties.get("versionName", "")
    if not re.fullmatch(r"\d+\.\d+\.\d+", current_version):
        raise SystemExit(f"versionName inválida em version.properties: {current_version!r}")
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)

    source = git(repo, "rev-parse", args.ref).decode().strip()
    hashes = git(repo, "rev-list", "--reverse", "--topo-order", source).decode().split()
    if not hashes:
        raise SystemExit("nenhum commit alcançável a partir de --ref (clone raso?)")

    curated_changelog = curated["changelog"]
    curated_items = sum(len(v["itens"]) for v in curated_changelog["versoes"])
    if len(curated_changelog["versoes"]) != 11 or curated_items != 113:
        raise SystemExit(
            f"changelog curado divergiu: {len(curated_changelog['versoes'])} versões, "
            f"{curated_items} itens (esperado 11/113)"
        )
    release_versions = releases.get("versoes", [])
    if not release_versions:
        raise SystemExit("releases.json sem versões posteriores à curadoria")
    def semver(version: str) -> tuple[int, int, int]:
        if not re.fullmatch(r"\d+\.\d+\.\d+", version):
            raise SystemExit(f"versão pública inválida: {version!r} (esperado X.Y.Z)")
        return tuple(int(part) for part in version.split("."))  # type: ignore[return-value]
    all_versions = curated_changelog["versoes"] + release_versions
    numbers = [v["numero"] for v in all_versions]
    if len(numbers) != len(set(numbers)) or numbers != sorted(numbers, key=semver):
        raise SystemExit(f"versões públicas duplicadas ou fora de ordem: {numbers}")
    if numbers[-1] != current_version:
        raise SystemExit(
            f"versão atual divergiu: version.properties={current_version}, "
            f"última de releases.json={numbers[-1]}"
        )
    changelog = dict(curated_changelog)
    changelog["versoes"] = all_versions
    changelog["versao_atual"] = current_version
    total_items = sum(len(v["itens"]) for v in all_versions)
    release_commit_version = {}
    for version in release_versions:
        for item in version["itens"]:
            for origin in item.get("commits_origem", []):
                release_commit_version[origin["hash"]] = version["numero"]
    curated_commits: dict = curated["commits_curados"]
    missing = [h for h in curated_commits if h not in hashes]
    if missing:
        raise SystemExit(
            f"{len(missing)} commits curados não alcançáveis de {source[:12]}; "
            "o pacote não pode perder os 145 originais"
        )
    for item_version in changelog["versoes"]:
        for item in item_version["itens"]:
            for origin in item["commits_origem"]:
                if origin["hash"] not in hashes:
                    raise SystemExit(f"item público aponta para hash ausente: {origin}")

    index = []
    detail = []
    diff_index = {}
    patch_stream = bytearray()
    secret_hits: list[str] = []
    push_counts = {"alta": 0, "media": 0, "desconhecida": 0}

    for seq, commit in enumerate(hashes, start=1):
        fmt = "%H%x1f%P%x1f%an%x1f%ae%x1f%aI%x1f%cn%x1f%ce%x1f%cI%x1f%s%x1f%B"
        raw = git(repo, "show", "-s", f"--format={fmt}", commit).decode(
            "utf-8", "surrogateescape"
        )
        fields = raw.split("\x1f", 9)
        _, parents_raw, a_name, a_email, a_date, c_name, c_email, c_date, subject, message = fields
        parents = parents_raw.split() if parents_raw.strip() else []
        files = commit_files(repo, commit, parents)
        additions = sum(f["additions"] for f in files)
        deletions = sum(f["deletions"] for f in files)

        curated_entry = curated_commits.get(commit)
        if curated_entry is not None:
            if curated_entry["seq_original"] != seq:
                raise SystemExit(
                    f"ordem histórica mudou: {commit[:12]} era seq "
                    f"{curated_entry['seq_original']}, agora é {seq}"
                )
            papel = curated_entry["papel"]
            versao = curated_entry["versao_publica"]
            analise = curated_entry["analise"]
            push = curated_entry["push"]
            confianca = (
                "alta" if push["certeza"].endswith("alta_confianca") else "media"
            )
        elif commit in release_commit_version:
            papel = "contribui para a versão"
            versao = release_commit_version[commit]
            analise = None
            push = None
            confianca = "desconhecida"
        else:
            papel = "não catalogado"
            versao = None
            analise = None
            push = None
            confianca = "desconhecida"
        push_counts[confianca] += 1

        patch = commit_patch(repo, commit, parents)
        diff_index[str(seq)] = {"offset": len(patch_stream), "length": len(patch)}
        patch_stream.extend(patch)
        secret_hits += scan_secrets(f"diff seq {seq}", patch.decode("utf-8", "replace"))
        secret_hits += scan_secrets(f"mensagem seq {seq}", message)

        index.append(
            {
                "seq": seq,
                "hash": commit,
                "short": commit[:7],
                "subject": subject,
                "date": a_date,
                "author": a_name,
                "additions": additions,
                "deletions": deletions,
                "files_changed": len(files),
                "papel": papel,
                "versao_publica": versao,
                "push_confianca": confianca,
                "tem_analise": analise is not None,
            }
        )
        detail.append(
            {
                "seq": seq,
                "hash": commit,
                "parents": parents,
                "author": {"name": a_name, "email": a_email, "date": a_date},
                "committer": {"name": c_name, "email": c_email, "date": c_date},
                "subject": subject,
                "message": message.rstrip("\n"),
                "files": files,
                "additions": additions,
                "deletions": deletions,
                "papel": papel,
                "versao_publica": versao,
                "analise": analise,
                "push": push,
            }
        )

    if secret_hits:
        for hit in secret_hits:
            print(f"SEGREDO: {hit}", file=sys.stderr)
        raise SystemExit("varredura de segredos reprovou o pacote; nada foi escrito")

    generated_at = args.generated_at or git(
        repo, "show", "-s", "--format=%cI", source
    ).decode().strip()
    meta = {
        "schema": 1,
        "gerado_em": generated_at,
        "commit_fonte": source,
        "total_commits": len(hashes),
        "total_commits_curados": len(curated_commits),
        "total_versoes_publicas": len(changelog["versoes"]),
        "total_itens_publicos": total_items,
        "versao_atual": current_version,
        "pushes": {
            "reconstruidos_alta": push_counts["alta"],
            "reconstruidos_media": push_counts["media"],
            "nao_reconstruidos": push_counts["desconhecida"],
            "confirmados_por_eventos": 0,
            "indisponiveis": 1,
        },
        "origem_curadoria": curated["origem"],
        "commit_fonte_curadoria": curated["commit_fonte_curadoria"],
    }

    def write_json(name: str, payload, indent=None) -> None:
        text = json.dumps(payload, ensure_ascii=False, indent=indent, separators=None if indent else (",", ":"))
        hits = scan_secrets(name, text)
        if hits:
            raise SystemExit(f"varredura reprovou {name}: {hits}")
        (out / name).write_text(text + "\n", encoding="utf-8")

    write_json("meta.json", meta, indent=1)
    write_json("changelog.json", changelog)
    write_json("commits-index.json", index)
    write_json("commits-detail.json", detail)
    write_json("diffs-index.json", diff_index)
    write_json("builds-known.json", {"registros": curated["builds_conhecidos"]}, indent=1)
    with open(out / "diffs.patch.dat", "wb") as handle:
        with gzip.GzipFile(filename="", mode="wb", fileobj=handle, mtime=0, compresslevel=9) as gz:
            gz.write(bytes(patch_stream))

    print(
        f"pacote histórico: {len(hashes)} commits ({len(curated_commits)} curados), "
        f"{len(changelog['versoes'])} versões, {total_items} itens, "
        f"atual {current_version}, fonte {source[:12]} -> {out}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
