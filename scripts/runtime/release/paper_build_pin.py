"""Select an exact official stable Paper build for a disposable test."""
import re


def select_stable(builds, build_id=None, expected_sha=None):
    if not isinstance(builds, list):
        raise RuntimeError('Unexpected official build metadata')
    if (build_id is None) != (expected_sha is None):
        raise ValueError('An exact build and SHA-256 must be supplied together')
    if expected_sha is not None and re.fullmatch('[0-9a-f]{64}', expected_sha) is None:
        raise ValueError('Invalid pinned Paper SHA-256')
    stable = [build for build in builds if build.get('channel') == 'STABLE']
    if build_id is None:
        if not stable:
            raise RuntimeError('No official stable build for requested version; no fallback permitted')
        return stable[0]
    selected = [build for build in stable if build.get('id') == build_id]
    if len(selected) != 1:
        raise RuntimeError('Pinned Paper build absent or ambiguous; no fallback permitted')
    if selected[0]['downloads']['server:default']['checksums']['sha256'] != expected_sha:
        raise RuntimeError('Pinned Paper metadata SHA-256 differs')
    return selected[0]
