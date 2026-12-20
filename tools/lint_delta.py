"""Compare two :app:lintRelease XML files, without hiding existing issues."""
import argparse
from collections import Counter
from pathlib import Path
import xml.etree.ElementTree as ET


def findings(report, source_root=None):
    issues = ET.parse(report).getroot()
    if issues.tag != 'issues':
        raise ValueError(f'Not a Lint report: {report}')
    # Relocate the checkout, but retain source identity and repeated findings.
    root = (source_root or report.resolve().parents[3]).resolve()  # app/build/reports/*.xml
    rows = Counter()
    for issue in issues.findall('issue'):
        location = issue.find('location')
        file = Path(location.get('file')) if location is not None else Path('.')
        if file.is_relative_to(root):
            file = file.relative_to(root)
        line = issue.get('errorLine1', '').strip()
        rows[issue.get('severity'), issue.get('id'), str(file), issue.get('message'), line] += 1
    return rows


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('before', type=Path)
    parser.add_argument('after', type=Path)
    parser.add_argument('--before-root', type=Path)
    parser.add_argument('--after-root', type=Path)
    args = parser.parse_args()
    before = findings(args.before, args.before_root)
    after = findings(args.after, args.after_root)
    added, resolved = after - before, before - after
    print(f'Before {before.total()}, after {after.total()}, new {added.total()}, resolved {resolved.total()}')
    for (severity, check, file, message, _), count in added.items():
        print(f'{file}: {severity} [{check}] x{count}: {message}')
    raise SystemExit(bool(added))
