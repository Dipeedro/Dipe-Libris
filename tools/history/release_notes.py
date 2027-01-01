#!/usr/bin/env python3
"""Valida e gera notas de lançamento detalhadas do Dipe Libris.

Fonte única: version.properties + tools/history/releases.json. Cada versão
posterior à curadoria aprovada precisa de resumo, destaques e detalhe
explicado em cada item. O CI usa este script para reprovar notas ausentes,
publicar o step summary e anexar o arquivo de notas ao lado do APK.
"""
import argparse
import json
import os
import re
import sys
from pathlib import Path

TYPE_LABELS = {
    "novidade": "Novidades",
    "melhoria": "Melhorias",
    "correcao": "Correções",
    "remocao": "Remoções",
}
TYPE_ORDER = ["novidade", "melhoria", "correcao", "remocao"]


def read_version(path: Path) -> str:
    values = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            values[key.strip()] = value.strip()
    version = values.get("versionName", "")
    if not re.fullmatch(r"\d+\.\d+\.\d+", version):
        raise SystemExit(f"versionName inválida em {path}: {version!r}")
    return version


def load_and_validate(releases_path: Path, current_version: str) -> list[dict]:
    payload = json.loads(releases_path.read_text(encoding="utf-8"))
    versions = payload.get("versoes", [])
    if not versions:
        raise SystemExit("releases.json sem versões")
    if versions[-1].get("numero") != current_version:
        raise SystemExit(
            "notas divergiram da versão atual: "
            f"version.properties={current_version}, releases.json={versions[-1].get('numero')}"
        )
    errors: list[str] = []
    for version in versions:
        number = version.get("numero", "?")
        if len(str(version.get("resumo", "")).strip()) < 60:
            errors.append(f"{number}: resumo detalhado ausente ou curto demais")
        highlights = version.get("destaques", [])
        if not isinstance(highlights, list) or len(highlights) < 2:
            errors.append(f"{number}: pelo menos dois destaques são obrigatórios")
        elif any(len(str(item).strip()) < 25 for item in highlights):
            errors.append(f"{number}: destaque curto demais para explicar a mudança")
        items = version.get("itens", [])
        if not items:
            errors.append(f"{number}: sem itens de changelog")
        for index, item in enumerate(items, start=1):
            if len(str(item.get("texto", "")).strip()) < 20:
                errors.append(f"{number} item {index}: texto ausente ou curto demais")
            if len(str(item.get("detalhe", "")).strip()) < 60:
                errors.append(
                    f"{number} item {index}: detalhe explicado ausente ou curto demais"
                )
    if errors:
        raise SystemExit("notas de lançamento incompletas:\n- " + "\n- ".join(errors))
    return versions


def unique_commits(version: dict) -> list[dict]:
    seen: set[str] = set()
    commits: list[dict] = []
    for item in version.get("itens", []):
        for origin in item.get("commits_origem", []):
            commit_hash = origin.get("hash", "")
            if commit_hash and commit_hash not in seen:
                seen.add(commit_hash)
                commits.append(origin)
    return commits


def render_version(version: dict, heading_level: int = 2) -> list[str]:
    hashes = "#" * heading_level
    lines = [
        f"{hashes} {version['numero']} — {version['titulo']}",
        "",
        f"**Período:** {version.get('periodo', 'não informado')}",
        "",
        version["resumo"].strip(),
        "",
        f"{hashes}# Destaques",
        "",
    ]
    lines.extend(f"- {highlight.strip()}" for highlight in version["destaques"])
    lines.append("")
    grouped: dict[str, list[dict]] = {}
    for item in version["itens"]:
        grouped.setdefault(item.get("tipo", "melhoria"), []).append(item)
    for item_type in TYPE_ORDER + sorted(set(grouped) - set(TYPE_ORDER)):
        items = grouped.get(item_type, [])
        if not items:
            continue
        lines.extend([f"{hashes}# {TYPE_LABELS.get(item_type, item_type.title())}", ""])
        for item in items:
            lines.append(f"- **{item['texto'].strip()}**")
            lines.append(f"  {item['detalhe'].strip()}")
            origins = item.get("commits_origem", [])
            if origins:
                refs = ", ".join(
                    f"`{origin['hash'][:7]}`" for origin in origins if origin.get("hash")
                )
                if refs:
                    lines.append(f"  Commits: {refs}.")
        lines.append("")
    commits = unique_commits(version)
    if commits:
        lines.extend([f"{hashes}# Commits desta versão", ""])
        for origin in commits:
            seq = origin.get("seq")
            prefix = f"#{seq} " if seq else ""
            lines.append(f"- {prefix}`{origin['hash']}`")
        lines.append("")
    return lines


def render_notes(
    versions: list[dict],
    current_version: str,
    build_date: str,
    build_commit: str,
    version_code: str,
    run_number: str,
) -> str:
    current = versions[-1]
    lines = [
        f"# Dipe Libris v{current_version} — notas de lançamento",
        "",
        f"**Versão:** {current_version}  ",
        f"**Data do build:** {build_date}  ",
        f"**Arquivo do APK:** `Dipe Libris v{current_version}.apk`",
    ]
    if version_code:
        lines.append(f"**versionCode:** {version_code}  ")
    if run_number:
        lines.append(f"**GitHub Actions run:** {run_number}  ")
    if build_commit:
        lines.append(f"**Commit do build:** `{build_commit}`")
    lines.extend(
        [
            "",
            "## Como instalar",
            "",
            "Instale o APK por cima da versão já instalada, sem desinstalar o Libris. "
            "Assim a biblioteca local, as capas e o histórico de leitura são preservados. "
            "Se o Android pedir confirmação para atualizar, aceite a atualização do aplicativo existente.",
            "",
        ]
    )
    lines.extend(render_version(current, heading_level=2))
    lines.extend(
        [
            "---",
            "",
            "# Histórico detalhado das versões recentes",
            "",
            "As notas abaixo enriquecem retroativamente as versões 2.1.0 a "
            f"{versions[-2]['numero'] if len(versions) > 1 else current_version}. "
            "O histórico aprovado de 1.0.0 a 2.0.0 não foi alterado.",
            "",
        ]
    )
    for version in reversed(versions[:-1]):
        lines.extend(render_version(version, heading_level=2))
    return "\n".join(lines).rstrip() + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--releases", default="tools/history/releases.json")
    parser.add_argument("--version-properties", default="version.properties")
    parser.add_argument("--output", default=None, help="arquivo Markdown de notas")
    parser.add_argument("--summary-output", default=None, help="arquivo do step summary")
    parser.add_argument("--validate-only", action="store_true")
    parser.add_argument("--build-date", default=os.environ.get("BUILD_TIME_UTC", ""))
    parser.add_argument("--build-commit", default=os.environ.get("GITHUB_SHA", ""))
    parser.add_argument("--version-code", default=os.environ.get("CI_VERSION_CODE", ""))
    parser.add_argument("--run-number", default=os.environ.get("GITHUB_RUN_NUMBER", ""))
    args = parser.parse_args()

    current_version = read_version(Path(args.version_properties))
    versions = load_and_validate(Path(args.releases), current_version)
    print(
        f"notas detalhadas válidas: {len(versions)} versões, "
        f"atual {current_version}, {sum(len(v['itens']) for v in versions)} itens explicados"
    )
    if args.validate_only:
        return 0

    notes = render_notes(
        versions=versions,
        current_version=current_version,
        build_date=args.build_date or "data do build não informada",
        build_commit=args.build_commit,
        version_code=args.version_code,
        run_number=args.run_number,
    )
    if args.output:
        output = Path(args.output)
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(notes, encoding="utf-8")
        print(f"notas escritas em {output}")
    if args.summary_output:
        summary = Path(args.summary_output)
        summary.parent.mkdir(parents=True, exist_ok=True)
        with summary.open("a", encoding="utf-8") as handle:
            handle.write(notes)
            if not notes.endswith("\n"):
                handle.write("\n")
        print(f"step summary atualizado em {summary}")
    if not args.output and not args.summary_output:
        sys.stdout.write(notes)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
