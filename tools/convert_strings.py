#!/usr/bin/env python3
"""Turns the iOS app's Localizable.xcstrings into one JSON file per language under
app/src/main/assets/i18n, mapping each English source string to its translation.

The Android app looks strings up by their English text exactly as the iOS app does
(see i18n/Localization.kt), so the two share one catalogue. Swift's `%@` becomes
Java's `%s`; positional `%1$@` becomes `%1$s`.

Strings the Android app adds itself (Android wording where iOS names an iPhone
feature) live in tools/android_strings.json in the same shape and are merged in on
top.

Usage: tools/convert_strings.py <path to Localizable.xcstrings>
"""
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', 'app', 'src', 'main', 'assets', 'i18n')


def java_format(text):
    text = re.sub(r'%(\d+)\$@', r'%\1$s', text)
    return text.replace('%@', '%s').replace('%lld', '%d')


def main():
    source = sys.argv[1]
    catalogue = json.load(open(source, encoding='utf-8'))['strings']
    languages = {}
    for key, entry in catalogue.items():
        for lang, loc in entry.get('localizations', {}).items():
            unit = loc.get('stringUnit')
            if not unit:
                continue
            languages.setdefault(lang, {})[java_format(key)] = java_format(unit['value'])
    extra_path = os.path.join(HERE, 'android_strings.json')
    if os.path.exists(extra_path):
        extra = json.load(open(extra_path, encoding='utf-8'))
        for lang, table in extra.items():
            languages.setdefault(lang, {}).update(table)
    os.makedirs(OUT, exist_ok=True)
    for lang, table in sorted(languages.items()):
        if lang == 'en':
            continue
        with open(os.path.join(OUT, f'{lang}.json'), 'w', encoding='utf-8') as f:
            json.dump(table, f, ensure_ascii=False, sort_keys=True, indent=0)
        print(lang, len(table))


if __name__ == '__main__':
    main()
