"""Run each test in its own JVM. Print complete logs in stable discovery order."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]


def run(java, classpath, jobs):
    tests = sorted((ROOT / 'tests').glob('*Test.java'))
    if not tests or not 1 <= jobs <= 32:
        raise SystemExit('Expected *Test.java files and 1..32 workers')

    def launch(test):
        name = test.stem
        if name != 'RulesTest':
            name = 'io.github.mianxyz.fanqiecustomizer.' + name
        return subprocess.run([java, '-cp', classpath, name], cwd=ROOT,
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT)

    failed = []
    with ThreadPoolExecutor(max_workers=jobs) as pool:
        for test, result in zip(tests, pool.map(launch, tests), strict=True):
            sys.stdout.buffer.write(result.stdout)
            sys.stdout.buffer.flush()
            if result.returncode:
                failed.append(f'{test.stem} (exit {result.returncode})')
    if failed:
        raise SystemExit('Java tests failed: ' + ', '.join(failed))
    print(f'Java test classes passed: {len(tests)}')


if __name__ == '__main__':
    run(sys.argv[1], sys.argv[2], int(sys.argv[3]))
