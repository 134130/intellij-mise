# Issue 514 Django Reproduction

Minimal Django project for reproducing issue #514: PyCharm loads mise env vars for a normal Python/Django run configuration, but not for debug.

## Setup

```sh
cd test/django
uv sync
```

## Command Line Check

```sh
mise run check-env
mise run server
```

Open http://127.0.0.1:8000/ and confirm `ISSUE514_DJANGO_MISE_ENV` is `loaded-from-mise-for-issue-514`.

## PyCharm Reproduction

1. Open `test/django` as a PyCharm project.
2. Create a Python run configuration for `manage.py`.
3. Use parameters `runserver 127.0.0.1:8000`.
4. Enable `Use environment variables from mise`.
5. Select `Use project settings`.
6. Set **Working directory** to `$ProjectFileDir$`. Run, then Debug the same configuration, stopping the server between launches.
7. Repeat Run and Debug with **Working directory** set to the absolute path of the same `test/django` directory. Keep the interpreter and other settings unchanged.
8. For each of the four launches, check the page at http://127.0.0.1:8000/.

Expected result: both Run and Debug show `ISSUE514_DJANGO_MISE_ENV=loaded-from-mise-for-issue-514` for either working-directory setting.
