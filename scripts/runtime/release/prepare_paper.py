#!/usr/bin/env python3
"""Checksum-verify an official stable or explicitly pinned beta Paper build and prepare only its disposable runtime cache."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import time
import urllib.request
from urllib.parse import urlparse

STABLE_VERSIONS=('1.21.11','26.2','26.3')
BETA_VERSION='26.4.1'
BETA_BUILD=90
BETA_SHA256='4fe63c65668d856c61fb827bdeaaad4388b3ef42a5ee7be0b49bf7aebe0dc52d'
USER_AGENT='InfinityExpansion2-CI/2.0.28 (https://github.com/wickidcow/SF_InfinityExpansion2)'


def fetch(url):
    error=None
    for attempt in range(4):
        try:
            with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':USER_AGENT}),timeout=90) as response:
                return response.read()
        except (OSError,TimeoutError) as failure:
            error=failure
            if attempt<3:time.sleep(2**attempt)
    raise RuntimeError('Unable to retrieve official Paper artifact') from error


def select_build(version):
    endpoint=f'https://fill.papermc.io/v3/projects/paper/versions/{version}/builds'
    if version==BETA_VERSION:
        build=json.loads(fetch(f'{endpoint}/{BETA_BUILD}'))
        if (not isinstance(build,dict) or build.get('id')!=BETA_BUILD
                or build.get('channel')!='BETA'
                or build['downloads']['server:default']['checksums']['sha256']!=BETA_SHA256):
            raise RuntimeError('Unexpected Paper beta build or checksum')
        return build
    if version not in STABLE_VERSIONS:
        raise ValueError('Unsupported Paper version')
    builds=json.loads(fetch(endpoint))
    if not isinstance(builds,list):raise RuntimeError('Unexpected official build metadata')
    stable=[build for build in builds if build.get('channel')=='STABLE']
    if not stable:raise RuntimeError('No official stable build for requested version; no fallback permitted')
    return stable[0]


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--version',required=True,choices=(*STABLE_VERSIONS,BETA_VERSION))
    parser.add_argument('--directory',required=True,type=Path)
    parser.add_argument('--java-home',required=True,type=Path)
    args=parser.parse_args()
    root=args.directory.resolve()
    if root.exists() and any(root.iterdir()):parser.error('Use a new empty cache directory, never an existing server')
    root.mkdir(parents=True,exist_ok=True)
    selected=select_build(args.version)
    download=selected['downloads']['server:default']
    url=download['url'];sha=download['checksums']['sha256']
    if urlparse(url).scheme!='https' or urlparse(url).hostname!='fill-data.papermc.io':
        raise RuntimeError('Unexpected Paper download host')
    if not re.fullmatch('[0-9a-f]{64}',sha):raise RuntimeError('Invalid official checksum')
    data=fetch(url)
    if hashlib.sha256(data).hexdigest()!=sha:raise RuntimeError('Official Paper SHA-256 mismatch')
    (root/'server.jar').write_bytes(data)
    (root/'official-build.json').write_text(json.dumps({'version':args.version,'build':selected,'verified_sha256':sha},indent=2)+'\n')
    with (root/'bootstrap.log').open('w') as log:
        subprocess.run([str(args.java_home/'bin/java'),'-Dpaperclip.patchonly=true','-jar','server.jar'],
                       cwd=root,stdout=log,stderr=subprocess.STDOUT,check=True,timeout=240)
    if not list((root/'libraries').rglob('*.jar')):raise RuntimeError('Paperclip did not prepare the runtime library cache')
    print(f'Prepared official {selected["channel"]} Paper {args.version}, build {selected.get("id")}; SHA-256 {sha}')

if __name__=='__main__':main()
