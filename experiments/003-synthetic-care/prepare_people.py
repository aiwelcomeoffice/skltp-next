"""One-time online preparation. Never called by the offline suite."""

from urllib.request import urlopen

from identities import IdentityError, SOURCE, SOURCE_SPEC, load_pool, verify_source


def prepare():
    if SOURCE.exists():
        return len(load_pool())
    with urlopen(SOURCE_SPEC["url"], timeout=30) as response:
        raw = response.read()
    count = len(verify_source(raw))
    SOURCE.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    # Exclusive creation keeps an existing file intact even on a concurrent run.
    with SOURCE.open("xb") as target:
        target.write(raw)
    return count


if __name__ == "__main__":
    try:
        print("Verified source, unique entries:", prepare())
    except IdentityError as error:
        raise SystemExit(str(error)) from None
    except OSError:
        raise SystemExit("blocked: source preparation failed") from None
