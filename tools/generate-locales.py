#!/usr/bin/env python3
"""Validate UTF-8 translation catalogs and generate native Android resources."""
from __future__ import annotations

import argparse
import json
from pathlib import Path
import re
import sys
from xml.etree import ElementTree
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parent.parent
TAGS = [
    'zh-Hans', 'zh-Hant', 'yue-Hant',
    'es', 'hi', 'ar', 'fr', 'bn', 'pt', 'ru', 'ur', 'id', 'de', 'ja',
    'mr', 'te', 'tr', 'ta', 'vi', 'ko', 'fa', 'sw', 'jv', 'it', 'pa',
    'gu', 'th', 'kn', 'pl', 'uk', 'ml', 'ro', 'nl',
]
PLACEHOLDER = re.compile(r'%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z%]')


def resource_directory(tag: str) -> str:
    # Android resource lookup retains the legacy Indonesian qualifier, while
    # LocaleManager and the language picker use the modern BCP 47 tag "id".
    return 'values-in' if tag == 'id' else 'values-b+' + tag.replace('-', '+')


def unique_pairs(pairs: list[tuple[str, str]]) -> dict[str, str]:
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f'duplicate string key: {key}')
        result[key] = value
    return result


def catalog(path: Path) -> dict[str, str]:
    result = json.loads(path.read_text(encoding='utf-8'), object_pairs_hook=unique_pairs)
    if not isinstance(result, dict):
        raise ValueError(f'{path}: catalog must be a JSON object')
    return result


def android_string(value: str) -> str:
    # Keep meaningful joiners in Persian and other scripts; escape only Android/XML syntax.
    return escape(value.replace('\\', '\\\\').replace('\n', r'\n')
                  .replace("'", r"\'").replace('"', r'\"'))


def generate(tag: str, values: dict[str, str], reference: dict[str, str]) -> str:
    if set(values) != set(reference):
        raise ValueError(f'{tag}: missing={sorted(set(reference)-set(values))}, '
                         f'extra={sorted(set(values)-set(reference))}')
    lines = ['<?xml version="1.0" encoding="utf-8"?>',
             '<!-- Generated from translations/' + tag + '.json; edit that catalog. -->',
             '<resources>']
    unchanged = []
    for key, original in reference.items():
        value = values[key]
        if not isinstance(value, str) or not value.strip():
            raise ValueError(f'{tag}:{key}: translation must be a nonempty string')
        if sorted(PLACEHOLDER.findall(original)) != sorted(PLACEHOLDER.findall(value)):
            raise ValueError(f'{tag}:{key}: formatting placeholders differ')
        if value.count('\n') != original.count('\n') or r'\n' in value:
            raise ValueError(f'{tag}:{key}: paragraph breaks differ; use decoded newline characters')
        if any(ord(char) < 32 and char not in '\n\t' for char in value):
            raise ValueError(f'{tag}:{key}: invalid control character')
        if value == original:
            unchanged.append(key)
        lines.append(f'    <string name="{key}">{android_string(value)}</string>')
    if len(unchanged) > 12:
        raise ValueError(f'{tag}: too many unchanged English strings ({len(unchanged)})')
    lines.append('</resources>')
    result = '\n'.join(lines) + '\n'
    ElementTree.fromstring(result)
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='Validate catalogs and generated files without writing')
    parser.add_argument('--available', action='store_true', help='During authoring, process only existing catalogs')
    args = parser.parse_args()
    reference = catalog(ROOT / 'translations/en.json')
    base = ElementTree.parse(ROOT / 'app/src/main/res/values/strings.xml').getroot()
    base_keys = {item.attrib['name'] for item in base.findall('string')
                 if item.attrib.get('translatable') != 'false'}
    if base_keys != set(reference):
        raise ValueError('English catalog and default Android resources have different keys')
    config_tags = {locale.attrib['{http://schemas.android.com/apk/res/android}name']
                   for locale in ElementTree.parse(ROOT / 'app/src/main/res/xml/locales_config.xml').getroot()}
    if config_tags != set(TAGS) | {'en'}:
        raise ValueError('Android locale configuration does not match the supported languages')
    processed = 0
    for tag in TAGS:
        source = ROOT / 'translations' / (tag + '.json')
        if args.available and not source.exists():
            continue
        rendered = generate(tag, catalog(source), reference)
        destination = ROOT / 'app/src/main/res' / resource_directory(tag) / 'strings.xml'
        if args.check:
            if not destination.exists() or destination.read_text(encoding='utf-8') != rendered:
                raise ValueError(f'{tag}: generated Android strings are missing or stale')
        else:
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_text(rendered, encoding='utf-8')
        processed += 1
    print(f'{processed} translation catalogs validated; {len(reference)} strings each; '
          f'{processed * len(reference)} translations; placeholders and Android XML checked.')
    return 0


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except (ValueError, OSError, json.JSONDecodeError, ElementTree.ParseError) as error:
        print(str(error), file=sys.stderr)
        raise SystemExit(1)
