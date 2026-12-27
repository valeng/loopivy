"""Looks for videos with yt-dlp. Warms up on the video of its options, then reads links and answers each with a line.

A look has slow steps that are the same for all videos, so this program does them once:
- Reading YouTube's player, until YouTube changes it. yt-dlp can keep the result on the disk, but has that switched
  off, because it never deletes old ones.
- Loading that result into QuickJS. yt-dlp starts QuickJS for each video, and this keeps one that has it.

It uses inner parts of yt-dlp, so after a new version of yt-dlp, try links on a TV again.
"""
import json
import subprocess
import sys

from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP
from yt_dlp.extractor.youtube.jsc._builtin.quickjs import QuickJSJCP
import yt_dlp

# Start the lines with an answer, among all else that yt-dlp says.
FOUND = '='
REFUSED = '!'

# Its first line is the player, and each one after that a list of challenges.
SOLVER = '''
const solvers = {};
const solve = ({type, challenges}) => {
  try {
    return {type: 'result', data: Object.fromEntries(challenges.map((it) => [it, solvers[type](it)]))};
  } catch (problem) {
    return {type: 'error', error: String(problem)};
  }
};
Function('_result', JSON.parse(std.in.getline()))(solvers);
for (let line; (line = std.in.getline()) !== null;) {
  std.out.puts(JSON.stringify({type: 'result', responses: JSON.parse(line).map(solve)}) + '\\n');
  std.out.flush();
}
'''


class Solver:
    """QuickJS with one player loaded. It ends when this program does, because then its input ends."""

    def __init__(self, quickjs, player):
        self.player = player
        self.process = subprocess.Popen(
            [quickjs, '--std', '--eval', SOLVER],
            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, encoding='utf-8')
        self.send(player)

    def send(self, value):
        self.process.stdin.write(json.dumps(value) + '\n')
        self.process.stdin.flush()

    def solve(self, challenges):
        self.send(challenges)
        answer = self.process.stdout.readline()
        json.loads(answer)
        return answer


class KnownPlayer(str):
    """The script that yt-dlp runs for a player that was read before, and what is in it."""


construct_script = EJSBaseJCP._construct_stdin
run_script = QuickJSJCP._run_js_runtime
solver = None


def construct(provider, player, preprocessed, requests):
    script = construct_script(provider, player, preprocessed, requests)
    if not preprocessed:
        return script
    script = KnownPlayer(script)
    script.player = player
    script.challenges = [{'type': it.type.value, 'challenges': it.input.challenges} for it in requests]
    return script


def keep(provider, player):
    global solver
    if solver and solver.player != player:
        forget()
    solver = solver or Solver(provider.runtime_info.path, player)


def forget():
    global solver
    if solver:
        solver.process.kill()
        solver.process.wait()
    solver = None


def run(provider, script):
    try:
        if isinstance(script, KnownPlayer):
            keep(provider, script.player)
            return solver.solve(script.challenges)
    except (OSError, ValueError):
        # The way of yt-dlp takes longer, but needs nothing kept.
        forget()
    answer = run_script(provider, script)
    try:
        player = json.loads(answer).get('preprocessed_player')
        if player:
            keep(provider, player)
    except (OSError, ValueError):
        forget()
    return answer


def look(youtube, address):
    try:
        video = youtube.extract_info(address, download=False)
        return FOUND + json.dumps(youtube.sanitize_info(video))
    except Exception as problem:
        return REFUSED + ' '.join(str(problem).split())


def main():
    EJSBaseJCP._ENABLE_PREPROCESSED_PLAYER_CACHE = True
    EJSBaseJCP._construct_stdin = construct
    QuickJSJCP._run_js_runtime = run
    options = yt_dlp.parse_options()
    with yt_dlp.YoutubeDL(options.ydl_opts) as youtube:
        for address in options.urls:
            look(youtube, address)
        for address in iter(sys.stdin.readline, ''):
            print(look(youtube, address.strip()), flush=True)


if __name__ == '__main__':
    main()
