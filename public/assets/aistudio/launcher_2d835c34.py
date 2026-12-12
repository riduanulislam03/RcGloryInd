import os
import sys
import traceback
import threading
class AndroidLog:
    """Line-buffered stream: never split a terminal line on flush()."""
    def __init__(self):
        self.pending = ''
        self.lock = threading.RLock()
    def write(self, text):
        if not text:
            return 0
        else:
            text = str(text)
            with self.lock:
                self.pending += text
                while '\n' in self.pending:
                    line, self.pending = self.pending.split('\n', 1)
                    from com.alwaysmaruf.glory import BotService
                    BotService.logFromPython(line.rstrip('\r'))
            return len(text)
    def flush(self):
        return
    def finish(self):
        with self.lock:
            if self.pending:
                from com.alwaysmaruf.glory import BotService
                BotService.logFromPython(self.pending.rstrip('\r'))
                self.pending = ''
    def isatty(self):
        return True
    @property
    def encoding(self):
        return 'utf-8'
    @property
    def errors(self):
        return 'replace'
    def writable(self):
        return True
def run_bot(clan_id, bot_source=None, region='BD'):
    base = os.path.dirname(__file__)
    bot_dir = base
    if bot_dir not in sys.path:
        sys.path.insert(0, bot_dir)
    os.chdir(bot_dir)
    os.environ['TERM'] = 'xterm-256color'
    os.environ['FORCE_COLOR'] = '1'
    os.environ['CLICOLOR_FORCE'] = '1'
    os.environ.pop('NO_COLOR', None)
    allowed_regions = {'TW', 'IND', 'BR', 'EUROPE', 'US', 'PK', 'SAC', 'ID', 'BD', 'NA', 'ME', 'SG', 'RU', 'VN', 'TH'}
    selected_region = str(region or 'BD').strip().upper()
    if selected_region not in allowed_regions:
        selected_region = 'BD'
    os.environ['FF_BOT_REGION'] = selected_region
    os.environ['FF_BOT_CLAN'] = str(clan_id)
    os.environ.pop('FF_BOT_GENERATED', None)
    android_stdout = AndroidLog()
    android_stderr = AndroidLog()
    sys.stdout = android_stdout
    sys.stderr = android_stderr
    try:
        import colorama
        _colorama_init = colorama.init
        def _android_colorama_init(*args, **kwargs):
            kwargs['convert'] = False
            kwargs['strip'] = False
            kwargs['wrap'] = False
            return _colorama_init(*args, **kwargs)
        colorama.init = _android_colorama_init
    except ImportError:
        pass
    def no_execv(*args, **kwargs):
        raise SystemExit('Bot process restart requested')
    os.execv = no_execv
    try:
        if bot_source is not None:
            source = bytes(bot_source)
            runtime_label = os.path.join(base, '<glory-memory>')
            namespace = {'__name__': '__main__', '__file__': runtime_label, '__package__': None, '__builtins__': __builtins__}
            exec(compile(source, runtime_label, 'exec'), namespace, namespace)
            del source
        else:
            import runpy
            runpy.run_module('bot', run_name='__main__', alter_sys=True)
    except SystemExit:
        raise
    except BaseException:
        traceback.print_exc()
        raise
    finally:
        android_stdout.finish()
        android_stderr.finish()