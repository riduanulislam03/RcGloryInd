import json, struct, ast, asyncio, aiohttp, urllib3, time, os, sys, ssl, uuid, random, socket, hmac, hashlib, string
from Crypto.Cipher import AES
from Crypto.Util.Padding import pad
from google_play_scraper import app as play_scraper 
from datetime import datetime 
from colorama import Fore, Style, init as colorama_init
from cfonts import render as cfonts_render

import random as _random
import requests as _requests
import httpx as _httpx

sys.dont_write_bytecode = True
urllib3.disable_warnings()
colorama_init()

# UI HELPERS
B     = Style.BRIGHT
RST   = Style.RESET_ALL
UI_W  = 60

def _ts():
    return datetime.now().strftime("%H:%M:%S")

def ui_log(tag, msg, color=Fore.CYAN, msg_color=Fore.WHITE):
    print(f"{Style.DIM}{Fore.WHITE}{_ts()}{RST} {B}{color}[{tag:^8}]{RST} {B}{msg_color}{msg}{RST}", flush=True)

def ui_box(title, rows, color=Fore.CYAN):
    """rows = [(label, value, value_color), ...]  (no right border -> wide chars safe)"""
    out = [f"{B}{color}╭─ {title} {'─' * max(2, UI_W - len(title) - 4)}{RST}"]
    for label, value, vc in rows:
        out.append(f"{B}{color}│{RST} {B}{Fore.WHITE}{label:<11}{color}:{RST} {B}{vc}{value}{RST}")
    out.append(f"{B}{color}╰{'─' * (UI_W - 1)}{RST}")
    return "\n".join(out)

def ui_input(label):
    try:
        return input(f"{B}{Fore.MAGENTA}  ╰─➤ {Fore.CYAN}{label} {Fore.WHITE}: {Fore.YELLOW}").strip()
    finally:
        print(RST, end="", flush=True)

def ui_banner():
    art = None
    if cfonts_render:
        try:
            art = cfonts_render("MARUF", font="block", colors=["red", "green"], align="center", space=True)
        except Exception:
            try:
                art = cfonts_render("MARUF")
            except Exception:
                art = None
    if art:
        print(art)
    else:
        print(f"\n{B}{Fore.MAGENTA}{'M A R U F':^{UI_W}}{RST}\n")
    print(f"{B}{Fore.YELLOW}{'YT, TT & TG : @always_maruf':^{UI_W}}{RST}")
    print(f"{B}{Fore.CYAN}{'─' * UI_W}{RST}")

# ------------------------------------------------------------------
# ACCOUNT REGISTER HELPERS
# ------------------------------------------------------------------
REGISTER_INTERVAL = 3.0
_last_register_ts = 0.0
_register_lock = asyncio.Lock()

async def _rate_limit_register():
    global _last_register_ts
    async with _register_lock:
        now = time.monotonic()
        wait = REGISTER_INTERVAL - (now - _last_register_ts)
        if wait > 0:
            await asyncio.sleep(wait)
        _last_register_ts = time.monotonic()


DEVICE_MODELS = [
    ("SM-E135F", "samsung SM-E135F", "Android 14"),
    ("SM-A125F", "samsung SM-A125F", "Android 12"),
    ("SM-A225F", "samsung SM-A225F", "Android 13"),
    ("SM-G991B", "samsung SM-G991B", "Android 13"),
    ("SM-M325F", "samsung SM-M325F", "Android 13"),
    ("Redmi Note 10", "Xiaomi Redmi Note 10", "Android 12"),
    ("Redmi Note 11", "Xiaomi Redmi Note 11", "Android 13"),
    ("M2101K7AG", "Xiaomi M2101K7AG", "Android 12"),
    ("CPH2219", "OPPO CPH2219", "Android 12"),
    ("CPH2365", "OPPO CPH2365", "Android 13"),
    ("vivo 1904", "vivo 1904", "Android 11"),
    ("V2111", "vivo V2111", "Android 12"),
    ("RMX3263", "realme RMX3263", "Android 12"),
    ("RMX3511", "realme RMX3511", "Android 13"),
    ("moto g(30)", "motorola moto g(30)", "Android 12"),
]
DEVICE_CPUS = ["ARMv7 VFPv3 NEON VMH", "ARMv8-A NEON", "ARMv7 VFPv3 NEON", "ARMv8.2-A NEON"]
DEVICE_GPUS = ["Adreno (TM) 640", "Adreno (TM) 610", "Adreno (TM) 619",
               "Mali-G52", "Mali-G57", "Mali-G68", "Mali-G77", "PowerVR Rogue GE8320"]
DEVICE_MEMS = ["1993", "2048", "3072", "4096", "6144"]


def generate_device_info():
    model, device_name, android = random.choice(DEVICE_MODELS)
    return {
        "model": model, "device_name": device_name, "android": android,
        "api": random.choice([30, 31, 32, 33, 34]),
        "build": ''.join(random.choices(string.ascii_uppercase + string.digits, k=6)),
        "cpu": random.choice(DEVICE_CPUS),
        "gpu": random.choice(DEVICE_GPUS),
        "mem": random.choice(DEVICE_MEMS),
        "mac": ':'.join(f"{random.randint(0,255):02x}" for _ in range(6)),
        "device_id": f"02-{uuid.uuid4()}",
    }


def generate_datadome():
    length = random.randint(150, 200)
    chars = string.ascii_letters + string.digits + "~_-.!*'()"
    return ''.join(random.choices(chars, k=length))


def generate_signature(s):
    return hmac.new(
        "2ee44819e9b4598845141067b281621874d0d5d7af9d8f7e00c1e54715b7d1e3".encode(),
        s.encode(), hashlib.sha256
    ).hexdigest()


def generate_password():
    """MARUF_ + 6 random digits"""
    return f"RcGlory{random.randint(100000, 999999)}"

def _reg_err(msg):
    ui_log("REG_ERR", msg, Fore.RED, Fore.RED)

# ------------------------------------------------------------------
# RANDOM HTTP CLIENT (aiohttp×2 → requests×2 → httpx×2 → repeat)
# ------------------------------------------------------------------
_CLIENT_CYCLE = ["aiohttp", "aiohttp", "requests", "requests", "httpx", "httpx"]
_client_cycle_idx = 0
_client_cycle_lock = asyncio.Lock()


async def _next_client():
    global _client_cycle_idx
    async with _client_cycle_lock:
        for _ in range(len(_CLIENT_CYCLE)):
            c = _CLIENT_CYCLE[_client_cycle_idx % len(_CLIENT_CYCLE)]
            _client_cycle_idx += 1
            if c == "aiohttp":
                return "aiohttp"
            if c == "requests" and _requests is not None:
                return "requests"
            if c == "httpx" and _httpx is not None:
                return "httpx"
        return "aiohttp"


async def _post_random(url, headers, data, timeout_total, timeout_connect, force_client=None):
    client = force_client if force_client else await _next_client()

    if client == "aiohttp":
        try:
            conn = aiohttp.TCPConnector(resolver=aiohttp.ThreadedResolver())
            async with aiohttp.ClientSession(connector=conn) as s:
                async with s.post(
                    url, headers=headers, data=data,
                    timeout=aiohttp.ClientTimeout(
                        total=timeout_total, connect=timeout_connect,
                    ),
                ) as r:
                    return r.status, await r.text()
        except Exception as e:
            _reg_err(f"aiohttp POST failed: {type(e).__name__}: {e}")
            return None, None

    elif client == "httpx" and _httpx is not None:
        try:
            async with _httpx.AsyncClient(
                timeout=_httpx.Timeout(timeout_total, connect=timeout_connect),
                follow_redirects=False,
                verify=False,
            ) as s:
                r = await s.post(url, headers=headers, content=data)
                return r.status_code, r.text
        except Exception as e:
            _reg_err(f"httpx POST failed: {type(e).__name__}: {e}")
            return None, None

    elif client == "requests" and _requests is not None:
        def _sync():
            try:
                r = _requests.post(
                    url, headers=headers, data=data,
                    timeout=(timeout_connect, timeout_total),
                    verify=False,
                    allow_redirects=False,
                )
                return r.status_code, r.text
            except Exception as e:
                _reg_err(f"requests POST failed: {type(e).__name__}: {e}")
                return None, None
        try:
            return await asyncio.to_thread(_sync)
        except Exception as e:
            _reg_err(f"requests thread failed: {type(e).__name__}: {e}")
            return None, None

    # fallback
    try:
        conn = aiohttp.TCPConnector(resolver=aiohttp.ThreadedResolver())
        async with aiohttp.ClientSession(connector=conn) as s:
            async with s.post(
                url, headers=headers, data=data,
                timeout=aiohttp.ClientTimeout(
                    total=timeout_total, connect=timeout_connect,
                ),
            ) as r:
                return r.status, await r.text()
    except Exception as e:
        _reg_err(f"fallback aiohttp POST failed: {type(e).__name__}: {e}")
        return None, None


version_url = 'https://version.common.redflamenco.com'
aes_key = bytes.fromhex("5967267463254445756836255a635e38")
aes_iv  = bytes.fromhex("366f795a4472323245337963686a4d25")
bio_text = "[B][C]Admin @riduanulislam03"
default_emote_id = 909000001

admin_uids = [14444444004, 5853144564]
accept_all_team_invite = True
auto_accept_friend = True
target_clan_id = 3105458988

game_version = None 
release_version = None 
login_url = None 
gop_url_1 = None 
gop_url_2 = None 
vercfg_sign = None 
field_106 = None 
access_token = None 
open_id = None 
platform = None 
account_id = None
region = None
jwt_token = None
server_url = None
timestamp = None
key = None
iv = None
stronghold_raw = None
nickname = None
chat_server = None
online_server = None
clan_id = None
clan_key = None
level = None
exp = None

chat_writer = None
online_writer = None

match_tasks = set()

def _spawn_match(json_data, account_id, region, game_version, stronghold_raw, shared=None):
    async def _run_and_signal():
        try:
            await process_game_udp(json_data, account_id, region, game_version, stronghold_raw)
        finally:
            # UDP match শেষ (স্বাভাবিক বা timeout যেভাবেই হোক) → cycle_done set করো
            # এতে _auto_play কে reconnect এর জন্য wait করতে হবে না
            if shared is not None:
                ev = shared.get("cycle_done", {}).get(account_id)
                if ev is not None and not ev.is_set():
                    ev.set()

    t = asyncio.create_task(_run_and_signal())
    match_tasks.add(t)
    t.add_done_callback(match_tasks.discard)
    return t

async def _wait_all(events, timeout):
    try:
        await asyncio.wait_for(
            asyncio.gather(*[e.wait() for e in events]), timeout=timeout
        )
        return True
    except asyncio.TimeoutError:
        return False

CMD_SYNC_TIME      = 2000

SENDOPTION_NONE     = 0
SENDOPTION_RELIABLE = 2
FLAG_ENCRYPTED      = 1

def decode_server_time(body):
    if body is None or len(body) < 1:
        return None
    try:
        tick, p = _rd_varint(body, 0)
        phase = body[p] if p < len(body) else 0
    except (IndexError, ValueError):
        return None
    return tick, phase

def exit_game(key, iv):
    fields = {
        1: 3
    }

    return create_packet(encode_protobuf(fields), '0324', key, iv)


def invite_player_in_team(target_uid, key, iv, region="BD"):
    fields = {
        1: 2,
        2: {
            1: int(target_uid),
            2: str(region),
            4: 1
        }
    }

    return create_packet(encode_protobuf(fields), '0524', key, iv)


def create_team_br_rank(region, game_version, key, iv):
    fields = {
        "1": 1,
        "2": {
            "2": "b'\\x01'",
            "3": 1,
            "4": 3,
            "5": "en",
            "8": [
                {
                    "1": "IDC1",
                    "2": 221,
                    "3": str(region)
                },
                {
                    "1": "IDC2",
                    "2": 231,
                    "3": str(region)
                },
                {
                    "1": "IDC3",
                    "2": 272,
                    "3": str(region)
                }
            ],
            "9": 2,
            "10": "b\"\\x01\\t\\n\\x0b\\x12\\x19 ')\"",
            "11": 1,
            "13": 1,
            "14": {
                "1": "088B823F7EAE48D802010100000000010014000200110002CAD64C0713F8F907467625141100000138e848dc0e748c3f6aa04d81000000ff00000100cacfa16d",
                "2": 39,
                "3": "b'\\x7fX[P\\x11\\x00\\x06N\\x07QQ\\x0c\\x01\\x05\\x06Q\\x06PQ\\x0c\\t\\n\\x0c\\x04\\x01\\r\\x05\\x00\\x01\\x0b\\x00\\x05\\x02\\r\\x04T\\x01V\\x02S\\x11\\x04\\x01O|\\\\GAK\\x19\\x06\\x1e\\x04\\x19\\x10\\x08\\x03K\\x05T\\x7ft\\x01ZhBc~}gKGtd[yw\\x0fw\\x0f`y\\x03\\x7f\\x7f\\x08\\x13\\x02E{ZgSwU\\x7fO\\x7fg~vQTvwOY{Q\\\\[[VTaF\\x0b\\x11S_]M\\x1ed}\\x1fvFB\\x04LdkfG\\x05AESHYEd\\x12K\\x7fME\\x08o}}[Fk\\x1eA\\r\\x0f\\x12\\x07\\x01IZrM`bEVrL^oU_\\tzcA\\x19\\x07cyAjAwvn\\x08\\x11\\tJF\\x02`\\x1cRbe\\x1ah\\x08rAoZ@RC~^K\\x1ax\\x19ZH@x\\x0c\\x14\\x07NuwPqZKAS|Y\\x1d\\x08Dsb\\x03~N@OrXVQ\\x05`}\\x0e\\x1a\\x08K\\x02XdCTFIg{B}sUi\\x00CD|`oCzm~P|g\\x08\\x13\\x02\\x01M\\x7fOx{Ee\\x05U\\x0b\\x01Y\\x05}HWp_Adj`BQd`]\\x06\\x0f\\x16\\x03Oq\\x1a\\x06Qab\\x07vC\\x1b\\x01_\\x05_c\\x07PC\\x19Z\\x03t\\x12w\\x1cb\\x02\\x0c\\x15\\x06IVJ~P@\\x7fkp\\x07cl\\x05Ahhq\\x00aEU\\x1dFJ\\x04~tr\\x08\\x11\\x03\\x06NDw\\x05\\x12P^G|Vz@^egKCB\\x04\\x05Ix\\x01@Y|Np\\n\\x16\\x07MYDFY{__\\\\t@SC_\\x1edtQAT\\x7fcF\\x19\\x0bajD\\x04'",
                "4": "{_]\\",
                "6": 12,
                "7": "b'\\x11db\\x02vaR\\x17\\x1d'",
                "8": str(game_version),
                "9": 3,
                "10": 1,
                "11": "b'\\x03bbSQ6zr1M2nBAtV2KyoVlcl7h0wG5Vf4Veb7Rdr3M42aCJ90Mf9yOnfgp3Q4dkH2h+SWYceZIWBvTsewdYHLs4/BQTLjbak2/7+9XX1hsJJrxVh1ABET+TN6q12DU7mX2DJ9ZbLH8UUfF6w1zqg255EseDe1wzjDM6Vt4mPthYmBRaLD4i1yySLB1osdH2jj5cktEt9O0f6Qpn0GqtrwVi8hMBGyzSxYWO1HAVeSnCQY2SzQ11RIxfmJ0wHhrq05uKhgr/fqIQbWKuNTctx15nAI8wBc+CZnwRg1ZBbGOfBEJCGEt/5DVSJ8i/4TG+2hDbYGgx38ICraQWHGSGcTJKr8/nf27u5kDM50jNRknSbqHkU4NFYgHL8dkAApKucL7+lvGRsdYhnD37tcvevANGxnnmg19Ql35mP2RYU9xGlbJm2w03FlCL/6m3tE3JOi6x6R4FONskAh346zsNMiohR4Dy1hslClH5Dn6PyEwoLeiW6INNQAYxcV0EWA7tTq2Fj7SwA2XUbziijxbsZ6AcWW8tar00z5+hVHEaEljDXA9c3XHWTdKAAIBLJPxigT0tm6o5UvLa4Vi29V5vE3rg7WHnXfBq26lNnMnEVuklaxerxZyu/tmQWen7Qzp+h2YHKTdRMn++Yz3slGAM4OGnU56ELtMnJT6FdqP6PNQb2dIJ5HwylS00T45LTvCA19/QzEJFo='"
            },
            "19": 329,
            "21": "b'7OR\\x19U'",
            "24": [
                {
                    "1": 3,
                    "2": 394
                },
                {
                    "1": 4,
                    "2": 391
                },
                {
                    "1": 5,
                    "2": 192
                },
                {
                    "1": 29,
                    "2": 204
                },
                {
                    "1": 22,
                    "2": 120
                },
                {
                    "1": 14,
                    "2": 175
                },
                "b'\\x08\\x15'"
            ],
            "27": "a_6534489873065906362"
        }
    }

    return create_packet(encode_protobuf(fields), '0524', key, iv)


def _rd_varint(b, p):
    v = 0
    sh = 0
    while p < len(b):
        c = b[p]; p += 1
        v |= (c & 0x7F) << sh
        if not (c & 0x80):
            return v, p
        sh += 7
        if sh > 70:
            break
    return v, p


def _wr_varint(o, v):
    v = int(v) & 0xFFFFFFFFFFFFFFFF
    while v >= 0x80:
        o.append((v & 0x7F) | 0x80); v >>= 7
    o.append(v)


def _wr_zig(o, v):
    _wr_varint(o, (int(v) << 1) ^ (int(v) >> 63))


def _wr_str(o, s):
    b = s.encode("utf-8") if isinstance(s, str) else bytes(s)
    _wr_zig(o, len(b)); o.extend(b)


def _wr_byte(o, v):
    o.append(int(v) & 0xFF)


def _put_varint(o, v):
    while v >= 0x80:
        o.append((v & 0x7F) | 0x80); v >>= 7
    o.append(v)


def _put_zig(o, v):
    v = int(v)
    _put_varint(o, ((v << 1) ^ (v >> 63)) & 0xFFFFFFFFFFFFFFFF)


def _put_string(o, s):
    raw = s.encode() if isinstance(s, str) else s
    _put_zig(o, len(raw)); o += raw


def _build_sync_time_ack(server_tick):
    o = bytearray()
    _put_varint(o, int(server_tick) & 0xFFFFFFFF)
    return bytes(o)


def build_ping_body(tick=None):
    if tick is None:
        tick = int(time.time() * 1000) & 0xFFFFFFFF
    o = bytearray()
    _put_zig(o, tick)
    _put_zig(o, 0)
    _put_zig(o, 0)
    _put_zig(o, 0)
    return bytes(o)


def _tea_enc_block(blk, k):
    y, z = struct.unpack("<2I", blk)
    s = 0
    for _ in range(16):
        s = (s + 0x9E3779B9) & 0xFFFFFFFF
        y = (y + ((((z << 4) & 0xFFFFFFFF) + k[0]) ^ (z + s) ^ ((z >> 5) + k[1]))) & 0xFFFFFFFF
        z = (z + ((((y << 4) & 0xFFFFFFFF) + k[2]) ^ (y + s) ^ ((y >> 5) + k[3]))) & 0xFFFFFFFF
    return struct.pack("<2I", y, z)


def _tea_dec_block(blk, k):
    y, z = struct.unpack("<2I", blk)
    s = (0x9E3779B9 << 4) & 0xFFFFFFFF
    for _ in range(16):
        z = (z - ((((y << 4) & 0xFFFFFFFF) + k[2]) ^ (y + s) ^ ((y >> 5) + k[3]))) & 0xFFFFFFFF
        y = (y - ((((z << 4) & 0xFFFFFFFF) + k[0]) ^ (z + s) ^ ((z >> 5) + k[1]))) & 0xFFFFFFFF
        s = (s - 0x9E3779B9) & 0xFFFFFFFF
    return struct.pack("<2I", y, z)


def tea_encrypt(data, key):
    SALT_LEN = 2
    ZERO_LEN = 7
    k = list(struct.unpack("<4I", key[:16]))
    n = 1 + SALT_LEN + len(data) + ZERO_LEN
    r = n % 8
    n += (8 - r if r else 0)
    pad = n - (1 + SALT_LEN + len(data) + ZERO_LEN)
    plain = bytearray(n)
    plain[0] = pad
    plain[1 + pad + SALT_LEN : 1 + pad + SALT_LEN + len(data)] = data
    out = bytearray(n)
    iv_p = iv_c = bytes(8)
    for off in range(0, n, 8):
        blk = bytes(a ^ b for a, b in zip(plain[off:off+8], iv_c))
        c = bytes(a ^ b for a, b in zip(_tea_enc_block(blk, k), iv_p))
        out[off:off+8] = c
        iv_p, iv_c = blk, c
    return bytes(out)


def tea_decrypt(buf, key):
    SALT_LEN = 2
    ZERO_LEN = 7
    if len(buf) < 16 or len(buf) % 8:
        return None
    k = list(struct.unpack("<4I", key[:16]))
    pad = _tea_dec_block(buf[0:8], k)[0] & 7
    out_len = len(buf) - pad - 1 - SALT_LEN - ZERO_LEN
    if out_len < 0:
        return None
    plain = bytearray(len(buf))
    iv_p = iv_c = bytes(8)
    for off in range(0, len(buf), 8):
        c = buf[off:off+8]
        t = bytes(a ^ b for a, b in zip(c, iv_p))
        blk = _tea_dec_block(t, k)
        plain[off:off+8] = bytes(a ^ b for a, b in zip(blk, iv_c))
        iv_p, iv_c = blk, c
    at = 1 + pad + SALT_LEN
    if bytes(plain[at + out_len:]) != bytes(ZERO_LEN):
        return None
    return bytes(plain[at:at + out_len])


def _crc7_table():
    t = []
    for b in range(256):
        c = 0
        for i in range(8):
            top = ((c >> 6) & 1) ^ ((b >> (7 - i)) & 1)
            c = (c << 1) & 0x7F
            if top:
                c ^= 0x09
        t.append(c)
    return t


CRC7 = _crc7_table()


def crc7_byte(crc, b):
    return CRC7[((crc << 1) ^ b) & 0xFF]


def crc7_u16(crc, v):
    return crc7_byte(crc7_byte(crc, v & 0xFF), (v >> 8) & 0xFF)


def crc7_buf(crc, data):
    for b in data:
        crc = CRC7[((crc << 1) ^ b) & 0xFF]
    return crc


def parse_mask(mask):
    if len(mask) != 5:
        return [0, 1, 2, 3, 4]
    o = [int(c) for c in mask]
    return o if sorted(o) == [0, 1, 2, 3, 4] else [0, 1, 2, 3, 4]


def is_reliable(cmd, so):
    if cmd == 2 or not 1 <= so <= 5:
        return False
    return bool((0x13 >> (so - 1)) & 1)


def gen_msg_key(cmd, so):
    if is_reliable(cmd, so):
        return random.randrange(90, 100)
    return random.randrange(100, 110)


def encode_udp(cmd, so, oid, flags, body, key, order):
    reliable = is_reliable(cmd, so)
    payload = tea_encrypt(body, key) if flags & 1 else body
    k = key[0]
    kk = k | (k << 8)
    m = {
        0: so ^ k,
        1: cmd ^ kk,
        2: oid ^ kk,
        3: flags ^ k,
        4: len(payload) ^ kk,
    }
    out = bytearray([gen_msg_key(cmd, so), 0])
    crc = 0
    for fid in order:
        if fid == 2 and not reliable:
            continue
        v = m[fid]
        if fid in (0, 3):
            crc = crc7_byte(crc, v)
            out.append(v)
        else:
            crc = crc7_u16(crc, v)
            out += struct.pack("<H", v)
    out += payload
    out[1] = crc7_buf(crc, payload)
    return bytes(out)


def decode_udp(pkt, key, order):
    if len(pkt) < 8:
        return None
    k  = key[0]
    kk = k | (k << 8)
    mk, crc = pkt[0], pkt[1]
    if not (90 <= mk <= 110):
        return None
    if crc7_buf(0, pkt[2:]) != crc:
        return None
    reliable = mk < 100
    hdr = 10 if reliable else 8
    if len(pkt) < hdr:
        return None
    off = 2
    f   = {2: 0}
    for fid in order:
        if fid == 2 and not reliable:
            continue
        if fid in (0, 3):
            f[fid] = pkt[off] ^ k
            off += 1
        else:
            f[fid] = struct.unpack_from("<H", pkt, off)[0] ^ kk
            off += 2
    payload = pkt[hdr:]
    body = tea_decrypt(payload, key) if f.get(3, 0) & 1 else payload
    return {
        "MsgKey":     mk,
        "Cmd":        f.get(1, 0),
        "OrderID":    f.get(2, 0),
        "Flags":      f.get(3, 0),
        "SendOption": f.get(0, 0),
        "reliable":   reliable,
        "body":       body,
    }


def build_udp_hello(account_id, prefix, key, order):
    raw = f"{int(account_id)}_{prefix}".encode()
    body = struct.pack("<i", len(raw)) + raw + bytes(9)
    return encode_udp(1, 1, 0, 1, body, key, order)


def split_jwt_token(jwt):
    raw = int(len(jwt) * 0.85)
    p1  = raw - (raw % 40)
    while 40 + 100 + p1 > 1300 and p1 > 40:
        p1 -= 40
    return jwt[:p1], jwt[p1:]


def build_join_prepare_body(tok1):
    o = bytearray()
    _put_string(o, tok1)
    return bytes(o)


def build_448_body(
    account_id, match_id, game_mode, map_id,
    country, client_version, client_version_code, client_url,
    session_tag, client_ip, client_fingerprint, token_part2,
    match_mode=2
):
    o = bytearray()
    _wr_varint(o, account_id)
    _wr_varint(o, match_id)
    _wr_byte(o, 1)
    _wr_byte(o, game_mode)
    _wr_varint(o, match_id)
    _wr_byte(o, map_id)
    _wr_byte(o, 0)
    _wr_varint(o, 0)
    _wr_varint(o, 0)
    _wr_byte(o, 0)
    _wr_byte(o, 0)
    _wr_byte(o, 0)
    _wr_byte(o, 1)
    _wr_byte(o, 1)
    _wr_byte(o, 3)
    _wr_byte(o, 1)
    _wr_byte(o, 1)
    _wr_str(o, country)
    _wr_varint(o, 0)
    _wr_byte(o, 1)
    _wr_byte(o, 3)
    _wr_byte(o, 0)
    _wr_byte(o, 1)
    _wr_byte(o, 0)
    _wr_byte(o, 0)
    _wr_byte(o, 4)
    _wr_str(o, client_version)
    _wr_str(o, client_version_code)
    _wr_str(o, client_url)
    _wr_byte(o, 0)
    _wr_byte(o, 0)
    _wr_varint(o, 0)
    _wr_byte(o, 0)
    _wr_varint(o, 0)
    _wr_str(o, "")
    _wr_byte(o, 1)
    _wr_str(o, "")
    _wr_str(o, "")
    _wr_byte(o, 0)
    _wr_varint(o, 0)
    _wr_varint(o, 0)
    _wr_byte(o, 0)
    _wr_byte(o, 0)
    _wr_byte(o, 0)
    _wr_varint(o, 0)
    _wr_str(o, "")
    _wr_varint(o, 0)
    _wr_byte(o, 0)
    _wr_byte(o, 1)
    _wr_byte(o, 0)
    _wr_byte(o, 0)
    _wr_varint(o, 0)
    _wr_varint(o, 0)
    _wr_byte(o, 0)
    _wr_byte(o, 1)
    _wr_str(o, "")
    _wr_varint(o, 0)
    _wr_byte(o, 0)
    _wr_byte(o, 0)
    _wr_byte(o, 3)
    _wr_byte(o, match_mode)
    _wr_byte(o, 0)
    _wr_varint(o, session_tag)
    _wr_byte(o, 2)
    _wr_byte(o, 0)
    _wr_str(o, client_ip)
    _wr_str(o, client_fingerprint)
    _wr_str(o, token_part2)
    return bytes(o)


async def process_game_udp(json_data, account_id, region, game_version, stronghold_raw):
    if not isinstance(json_data, dict):
        return

    f5 = json_data.get(5)
    if not isinstance(f5, dict):
        return

    if not f5.get(2) or not f5.get(4):
        return

    sock = None
    try:
        ip, port     = f5.get(2).split(":")
        port         = int(port)
        udp_key      = bytes.fromhex(f5.get(3))
        order        = parse_mask(str(f5.get(42)) if f5.get(42) else "01234")
        jwt_str      = f5.get(4)
        part1, part2 = split_jwt_token(jwt_str)
        prefix       = "3186"

        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.setblocking(False)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_RCVBUF, 1 << 20)
        sock.connect((ip, port))

        loop = asyncio.get_running_loop()

        hello = build_udp_hello(json_data.get(1), prefix, udp_key, order)
        await loop.sock_sendall(sock, hello)

        got_server_hello = False
        got_server_ack   = False
        deadline_hello   = loop.time() + 15.0
        last_send_hello  = loop.time()
        acked_hello_oids = set()

        while loop.time() < deadline_hello and not (got_server_hello and got_server_ack):
            try:
                data = await asyncio.wait_for(loop.sock_recv(sock, 65535), timeout=0.5)
            except asyncio.TimeoutError:
                if loop.time() - last_send_hello >= 1.0:
                    await loop.sock_sendall(sock, hello)
                    last_send_hello = loop.time()
                continue

            dec = decode_udp(data, udp_key, order)
            if dec is None:
                continue

            if dec["Cmd"] == 1 and not got_server_hello:
                got_server_hello = True
                if dec["OrderID"] not in acked_hello_oids:
                    acked_hello_oids.add(dec["OrderID"])
                    ack_pkt = encode_udp(2, 0, 0, 0, bytes([1, 0]), udp_key, order)
                    await loop.sock_sendall(sock, ack_pkt)

            if dec["Cmd"] == 2 and not got_server_ack and not got_server_hello:
                got_server_ack = True

            if got_server_hello and not got_server_ack:
                got_server_ack = True

        if not (got_server_hello and got_server_ack):
            return


        pkt_447 = encode_udp(447, 2, 0, 1, build_join_prepare_body(part1), udp_key, order)
        await loop.sock_sendall(sock, pkt_447)

        got_ack_447  = False
        deadline_447 = loop.time() + 10.0
        last_447     = loop.time()
        acked_oids   = set()

        while loop.time() < deadline_447 and not got_ack_447:
            try:
                data = await asyncio.wait_for(loop.sock_recv(sock, 65535), timeout=0.3)
            except asyncio.TimeoutError:
                if loop.time() - last_447 >= 1.0:
                    await loop.sock_sendall(sock, pkt_447)
                    last_447 = loop.time()
                continue

            dec = decode_udp(data, udp_key, order)
            if dec is None:
                continue

            if dec["Cmd"] == 2:
                got_ack_447 = True
                break

            if dec["reliable"] and dec["OrderID"] not in acked_oids:
                acked_oids.add(dec["OrderID"])
                req = (dec["OrderID"] + 1) & 0xFFFF
                ack_pkt = encode_udp(2, 0, 0, 0, struct.pack("<H", req), udp_key, order)
                await loop.sock_sendall(sock, ack_pkt)

        if not got_ack_447:
            return

        if isinstance(stronghold_raw, (bytes, bytearray)):
            stronghold_str = stronghold_raw.decode("utf-8", errors="ignore")
        else:
            stronghold_str = str(stronghold_raw) if stronghold_raw else "csoversea.stronghold.freefiremobile.com;0.0.0.0;34.126.76.45;34.87.177.14;34.87.170.230;35.185.183.57"

        fingerprint = "d21389b1e7a092f0d6516dbc3733e7e74467eacf82869f1d7ca440f94d594201"

        body_448 = build_448_body(
            account_id          = int(json_data.get(1)),
            match_id            = int(f5.get(1)),
            game_mode           = int(f5.get(7)),
            map_id              = int(f5.get(6)),
            country             = str(region),
            client_version      = str(game_version),
            client_version_code = "2019121229",
            client_url          = stronghold_str,
            session_tag         = int(time.time() * 1_000_000) & 0xFFFFFFFFFFFFFFFF,
            client_ip           = str(ip),
            client_fingerprint  = fingerprint,
            token_part2         = part2,
        )
        pkt_448 = encode_udp(448, 2, 1, 1, body_448, udp_key, order)
        await loop.sock_sendall(sock, pkt_448)

        main_acked_oids = set()
        game_over       = asyncio.Event()

        async def _recv_loop():
            last_recv = loop.time()
            NO_DATA_TIMEOUT = 30.0

            while not game_over.is_set():
                try:
                    data = await asyncio.wait_for(loop.sock_recv(sock, 65535), timeout=1.0)
                except asyncio.TimeoutError:
                    if loop.time() - last_recv > NO_DATA_TIMEOUT:
                        game_over.set()
                        break
                    continue
                except Exception as e:
                    game_over.set()
                    break

                last_recv = loop.time()

                dec = decode_udp(data, udp_key, order)
                if dec is None:
                    continue

                cmd  = dec["Cmd"]
                oid  = dec["OrderID"]
                body = dec["body"]

                if dec["reliable"] and oid not in main_acked_oids:
                    main_acked_oids.add(oid)
                    req = (oid + 1) & 0xFFFF
                    ack_pkt = encode_udp(2, 0, 0, 0, struct.pack("<H", req), udp_key, order)
                    try:
                        await loop.sock_sendall(sock, ack_pkt)
                    except Exception:
                        pass

                if cmd == 103:
                    game_over.set()
                    break

                if cmd == CMD_SYNC_TIME and body:
                    parsed = decode_server_time(body)
                    if parsed:
                        ack = encode_udp(CMD_SYNC_TIME, SENDOPTION_NONE, 0, 1,
                                         _build_sync_time_ack(parsed[0]), udp_key, order)
                        try:
                            await loop.sock_sendall(sock, ack)
                        except Exception:
                            pass


        async def _ping_loop():
            next_ping = loop.time() + 4.0

            while not game_over.is_set():
                now = loop.time()

                if now >= next_ping:
                    try:
                        ping_pkt = encode_udp(3, 0, 0, 0, build_ping_body(), udp_key, order)
                        await loop.sock_sendall(sock, ping_pkt)
                    except Exception:
                        pass
                    next_ping = now + 4.0

                sleep_sec = next_ping - loop.time()
                if sleep_sec > 0:
                    try:
                        await asyncio.wait_for(game_over.wait(), timeout=sleep_sec)
                        break
                    except asyncio.TimeoutError:
                        pass


        recv_task = asyncio.create_task(_recv_loop())
        ping_task = asyncio.create_task(_ping_loop())

        try:
            await asyncio.gather(recv_task, ping_task)
        except Exception as e:
            pass
        finally:
            recv_task.cancel()
            ping_task.cancel()
            for t in (recv_task, ping_task):
                try:
                    await t
                except (asyncio.CancelledError, Exception):
                    pass

    except Exception as e:
        pass
    finally:
        if sock:
            try:
                sock.close()
            except Exception:
                pass


def start_solo_lw(account_id, region, game_version, key, iv):
    fields = {
        "1": 1,
        "2": {
            "1": "b'\\x0b'",
            "2": 43,
            "7": [
                {
                    "1": "IDC1",
                    "2": 9,
                    "3": str(region)
                },
                {
                    "1": "IDC2",
                    "2": 29,
                    "3": str(region)
                },
                {
                    "1": "IDC3",
                    "2": 60,
                    "3": str(region)
                }
            ],
            "8": 1,            "9": "b\"\\x01\\t\\n\\x0b\\x12\\x19 ')\"",
            "11": 1,
            "12": {
                "1": "088B823F7EA964D7020101000000000D0014000100060002F8E7584E0F000000467625141100000138e848dc0e748c3f6aa04d81000000ff00000100cacfa16d",
                "2": 51,
                "3": "b'\\x7fXTP\\x10\\x05\\x02E\\x06QQ\\x0c\\x01\\n\\x06P\\x03TZ\\r\\t\\n\\x0c\\x04\\x0e\\r\\x04\\x05\\x05\\x00\\x01\\x05\\x02\\r\\x04[\\x01W\\x07W\\x1a\\x05\\x01O|\\\\HAJ\\x1c\\x02\\x15\\x05\\x19\\x10\\x08\\x03D\\x05Uzp\\n[hBc~rgJBpoZyw\\x0fw\\x00`x\\x06{t\\t\\x13\\x02E{UgRrQtN\\x7fg~v^TwrKRzQ\\\\[[YT`C\\x0f\\x1aR_]M\\x1ek}\\x1esBI\\x05LdkfH\\x05@@WCXEd\\x12KpMD\\rkv|[Fk\\x1eN\\r\\x0e\\x17\\x03\\nHZrM`mEWwHUnU_\\tzlA\\x18\\x02gr@jAwva\\x08\\x10\\x0cNM\\x03`\\x1cRbj\\x1ai\\rvJnZ@RCq^J\\x1f|\\x12[H@x\\x0c\\x1b\\x07Ops[pZKASsY\\x1c\\r@xc\\x03~N@@rYSU\\x0ea}\\x0e\\x1a\\x08D\\x02YaG_GIg{BrsTl\\x04HE|`oCum\\x7fUxl\\t\\x13\\x02\\x01MpOy~An\\x04U\\x0b\\x01Y\\n}IRtT@dj`B^daX\\x02\\x04\\x17\\x03Oq\\x1a\\tQ`g\\x03}B\\x1b\\x01_\\x05Pc\\x06UG\\x12[\\x03t\\x12w\\x13b\\x03\\t\\x11\\rHVJ~PO\\x7fju\\x03hm\\x05Ahh~\\x00`@Q\\x16GJ\\x04~t}\\x08\\x10\\x06\\x02EEw\\x05\\x12PQG}S~K_egKCM\\x04\\x04L|\\nAY|Np\\x05\\x16\\x06H]OGY{__StAVGT\\x1fdtQA[\\x7fbC\\x1d\\x00`jD\\x04'",
                "4": "z_]\\",
                "6": 12,
                "7": "b'\\x17vt\\rc\\x03\\x17\\x1d'",
                "8": str(game_version),
                "9": 3,
                "10": 1,
                "11": "b'\\x03bbSQ6yem94DMAtV2KyoVlStlRFBuPFciWfcJrVxuReL/4t1d+j3nMvO1f1VJYcd2d/mRvOrMSGQmFqxsq2yhqa4/Q2A1rddZdduFywnoPzNTGMS/+mXfyATpRcY9tsLhfNN+iZsNRogspIj4T/3xGeEsFzdkYEOyn2vPmPEHBy/6iyzT6N6seVxYBA1xwkawdeNZx6SAN23Qh5wu3gkHUXIM+1P8w+WVIUJzUcq6cc9HnXuIh9ewBIA/6W5cMLzIoYWVzdemQX0gZNFeNvlRxMLozmNxCptLVO2SXNCs0fdnSH/9TtRJJVCEFESWqJJ9zQdcrRDKYW5hzXiU28b0k1v27CTg4230qCIQeM/FV7YLBAOFvmQmA3Arp+R9AMrzEqwnMf1Khhq+TJS9x74/LyW/ajgHcbwruc17mO2ziZ1qUfcMpnFYHFsElR/wJiEvA2by5n4Gefjr4uqPSbrDiic2h9HrBu/YqFv8+put3KtEV3FEia5hpmArklxl+BDS7WH+cHZb36dpJ8ZqEIpV+T4cLaGZyd1c5rTQRfWx4eUxovmNSHx7wYDxceFZ5Du6aiJYi0NCHpuxyoYSRe7UKrMpMoiU/7KUJQKVLE9e5afA6KCTkjYbCg/1YsAOyg8PqWDJq2+FZoPVoEZPHD0fFECclt214KZ3VMsQ7NuB9ZaKfbonEqU3IgBAo5zdAS4f7FCjhNhrt3s='"
            },
            "20": [
                {
                    "1": 3,
                    "2": 394
                },
                {
                    "1": 4,
                    "2": 391
                },
                {
                    "1": 5,
                    "2": 192
                },
                {
                    "1": 29,
                    "2": 204
                },
                {
                    "1": 22,
                    "2": 120
                },
                {
                    "1": 14,
                    "2": 175
                },
                "b'\\x08\\x15'"
            ],
            "21": "a_6534489873065906362"
        }
    }

    return create_packet(encode_protobuf(fields), '0324', key, iv)


def exit_team(account_id, key, iv):
    fields = {
        1: 7,
        2: {
            1: int(account_id)
        }
    }

    return create_packet(encode_protobuf(fields), '0524', key, iv)


def create_br_evolution_team(region, game_version, key, iv):
    fields = {
        "1": 1,
        "2": {
            "2": "b'\\x01'",
            "3": 85,
            "4": 3,
            "5": "en",
            "8": [
                {
                    "1": "IDC2",
                    "2": 18446744073709551615,
                    "3": str(region)
                },
                {
                    "1": "IDC3",
                    "2": 18446744073709551615,
                    "3": str(region)
                },
                {
                    "1": "IDC1",
                    "2": 18446744073709551615,
                    "3": str(region)
                }
            ],
            "9": 1,
            "10": "b'\\x01\\x07\\t\\n\\x0b\\x12\\x19\\x1a \"\\')'",
            "11": 1,
            "13": 1,
            "14": {
                "1": "088B823F75E72D5402010100000000010013000200100002E0D167540F000000467625141100000138e848dc0e748c3f6aa04d81000000ff00000100cacfa16d",
                "2": 43,
                "3": "b'\\x7fX[V\\x17\\t\\x07E\\x05TS\\x0c\\x01\\x05\\x00W\\x0fQZ\\x0e\\x0c\\x08\\x0c\\x04\\x01\\x0b\\x03\\t\\x00\\x00\\x02\\x00\\x00\\r\\x04T\\x07P\\x0bR\\x1a\\x06\\x04M|\\\\GGM\\x10\\x07\\x15\\x06\\x1c\\x12\\x08\\x03K\\x03Rvu\\nXm@c~}aMNuoY|u\\x0fw\\x0ff\\x7f\\n~t\\n\\x16\\x00E{ZaU~TtMze~vQRp~NRyT^[[VRgO\\n\\x1aQZ_M\\x1ed{\\x19\\x7fGI\\x06IfkfG\\x03GLRC[@f\\x12K\\x7fKC\\x01nv\\x7f^Dk\\x1eA\\x0b\\t\\x1b\\x06\\nK_pM`bCP{MUmP]\\tzcG\\x1f\\x0ebrCoCwvn\\x0e\\x17\\x00KM\\x00e\\x1eRbe\\x1cn\\x01sJm_BRC~XM\\x13y\\x12XMBx\\x0c\\x14\\x01H|v[s_IAS|_\\x1b\\x01Ex`\\x06|N@Ot^_P\\x0ebx\\x0c\\x1a\\x08K\\x04^mB_DLe{B}uS`\\x01HFyboCzkxY}l\\n\\x16\\x00\\x01M\\x7fI~rDn\\x07P\\t\\x01Y\\x05{N^qTCah`BQbfT\\x07\\x04\\x14\\x06Mq\\x1a\\x06Wgk\\x06}A\\x1e\\x03_\\x05_e\\x01YB\\x12X\\x06v\\x12w\\x1cd\\x04\\x05\\x14\\rKSH~P@ymy\\x06hn\\x00Chhq\\x06gLT\\x16DO\\x06~tr\\x0e\\x17\\n\\x07EFr\\x07\\x12P^Az_{K\\\\`eKCB\\x02\\x03@y\\nB\\\\~Np\\n\\x10\\x01DXOD\\\\y__\\\\rFZBT\\x1cavQATyeO\\x18\\x00coF\\x04'",
                "4": "yZ_\\",
                "6": 12,
                "7": "b'\\x17\\x00\\x0c}Xe`\\x15\\x1d'",
                "8": str(game_version),
                "9": 3,
                "10": 1,
                "11": "b'\\x03bbSQ69FffPcRAdV2KyoVlQ9A7D7vFHmHKb+QNR0P/OO+dIWBLA2zgQ/uYw1wb+KaMHwTzDL3iPt6H4TxAcHoCElgUNTMsp3rZtE9gezzw1PNViHXclpnXQlCPDZ3GFSpeIRpgS8mvmxG43RdPmibe0G2rrBloBr5YcPCr0GS0+3ULe0NW+EuhsEQagECjD7xiI7aCEGPto2/PkH3GuN45xRK9MZqvKFc24TucPL29R3m3RxCKAlJbBrRvo5uB760+9WQluDjY+m9ceHe/BSnT/su4VL7WXu1ULm42mKklTnn7qW/Gn7s3thxaRXgIxBU8ISjyW/spYFw6qhmAT2hfyC/2VMW4gjy6bL9xlXfjPwU7dHg8eK8Cof7hvFX5mG69FTyuzR0EpNcryjFeVioRFC7eZVrcNfMCIlIfVZTAUGHgGzeqHQ5ERSbd2Ju/iC6Xg25txeleLLgEeaFerrfX4dGsocndVish4TV+CjLzJEbFnU27CdcsxEYpaXhe063SP//LbUb/ensKPwkMbhVW7oaBWi7df0zgDk69xNsB2NsRmLDHzS9duo1RAdwUugs4VB0YrNOJRnMzdxonQWprBwWgun/eKC8OaiPBXzhRDbooFxHWzwAKloePHUIrwd89xizOks='"
            },
            "19": 329,
            "21": "b'7OR\\x19'",
            "24": [
                {
                    "1": 3,
                    "2": 394
                },
                {
                    "1": 4,
                    "2": 391
                },
                {
                    "1": 5,
                    "2": 192
                },
                {
                    "1": 29,
                    "2": 204
                },
                {
                    "1": 22,
                    "2": 120
                },
                {
                    "1": 14,
                    "2": 175
                },
                "b'\\x08\\x15'"
            ],
            "27": "a_6534489873065906362",
            "30": "https://dl-sg-production.freefiremobile.com/D5A73B5E05EC88BB7181_7104104913_107_1767710870_0"
        }
    }

    return create_packet(encode_protobuf(fields), '0524', key, iv)


def start_br_evolution(account_id, region, key, iv):
    fields = {
        1: 9,
        2: {
            1: int(account_id),
            7: [
                {
                    "1": "IDC2",
                    "2": 18446744073709551615,
                    "3": str(region)
                },
                {
                    "1": "IDC3",
                    "2": 18446744073709551615,
                    "3": str(region)
                },
                {
                    "1": "IDC1",
                    "2": 18446744073709551615,
                    "3": str(region)
                }
            ]
        }
    }

    return create_packet(encode_protobuf(fields), '0524', key, iv)


def create_team_cs_rank(region, game_version, key, iv):
    fields = {
        "1": 1,
        "2": {
            "2": "b'\\x01'",
            "3": 15,
            "4": 3,
            "5": "en",
            "8": [
                {
                    "1": "IDC1",
                    "2": 48,
                    "3": str(region)
                },
                {
                    "1": "IDC2",
                    "2": 76,
                    "3": str(region)
                },
                {
                    "1": "IDC3",
                    "2": 99,
                    "3": str(region)
                }
            ],
            "9": 6,
            "10": "b\"\\x01\\x07\\t\\n\\x0b\\x12\\x19\\x1a ')\"",
            "11": 1,
            "13": 1,
            "14": {
                "1": "08F9A33B6E779711020427022222000000800003007D002FA91B08810D9B1C44467625140001040c38e848dc0e748c3f6aa04d81000000ff0b0e0702cacfa16d",
                "2": 333,
                "3": "b'\\x7fXY]\\x12\\x03\\x03L\\x02RR\\x0c\\x01\\x07\\x0bR\\x05US\\t\\n\\t\\x0c\\x04\\x03\\x00\\x06\\x03\\x04\\t\\x05\\x06\\x01\\r\\x04V\\x0cU\\x01V\\x13\\x01\\x02L|\\\\ELH\\x1a\\x03\\x1c\\x01\\x1a\\x13\\x08\\x03I\\x08W|q\\x03_kAc~\\x7fjHDqf^zt\\x0fw\\rmz\\x00z}\\r\\x10\\x01E{XjPtP}J|d~vSYutJ[~R_[[TYbE\\x0e\\x13V\\\\^M\\x1efp\\x1cuC@\\x01OgkfE\\x08BFVJ\\\\Fg\\x12K}@F\\x0bj\\x7fxXEk\\x1eC\\x00\\x0c\\x11\\x02\\x03L|qWCgB~QK@Jw\\x01Nb\\x02K~~ii\\x7fF\\x08RZ\\x05\\x12\\nOD\\x07c\\x1fRbg\\x17k\\x0bwCjYCRC|SH\\x19}\\x1b_KCx\\x0c\\x16\\nM\\x1dkbSBvCEswS\\x00ctk~\\x7fpfl\\x05zDEif\\r\\x1a\\x08I~hF\\\\gEGc\\\\fKE\\x07rtgD_Z\\x05L~z\\x7fY_\\r\\x10\\x01\\x01MQ\\x7frq\\x1cv\\x04\\x04I|\\x1aGKUkQ\\t^cgzgGb\\x03\\x07\\r\\x13\\x00Lq\\x1a\\x04\\\\ba\\x02tF\\x18\\x02_\\x05]n\\x04SF\\x1b_\\x00w\\x12w\\x1eo\\x01\\x0f\\x10\\x04LUI~PBrhs\\x02ai\\x06Bhhs\\rbFP\\x1fCI\\x07~tp\\x05\\x12\\x00\\x03LAt\\x06\\x12P\\\\J\\x7fU\\x7fB[fdKC@\\t\\x06J}\\x03EZ\\x7fNp\\x08\\x1b\\x04N\\\\FCZx__^yCPF]\\x1bgwQAVr`E\\x1c\\tdiG\\x04'",
                "4": "~\\^\\",
                "6": 12,
                "7": "b'\\x1cgPjwR\\x05\\x14\\x1d'",
                "8": str(game_version),
                "9": 3,
                "10": 1,
                "11": "b'\\x03bbSQ685GwGvEAtV2KyoVlRUWPioSjSwmlRKnCdyqJ6fOuzhrK7rd9zSBxZo3TEckEL2+OmZj+DDvXsVwn1emWV9Z9MFLCV4F43tG3Qux7wOvq+HCD7J7NDl13Piv5VshY6+1AJH481tcAJwoQxK4cJ+fcK2FvTZO4cSCPNhwPyG23hBRthYTFttGn9klO3Nfnp7k8P2qWlMZruQKJmErq3lchl6tC1bMtKauo+5zITgFSDa90vCCPKoUwt5+EWHp5wSKFT3rBL7dtQWubehBoudiBTbsilUhbV0+KimhcMtll4pCyEMnKTRVSD+c92tPdXmf/O01ibdR7JwwFeXn6rpeXOg7i6fhfZ5DEtSq1eSC0he0xt6wtLwMh8/beAAaxsUiwfx2Bggfst3Nks80E7t51iyH7sAXC6ALZY56jhSoMJxbaylApKP8cAPBX45duu4lAo2JAGUab7WWLnh4Zge0iH8qmDqf2vDG7NftZRmf0yVpemZgPJhE8/e37K2//+ee/sYvwhjvv9PxIAf1IWb6VPWIrxAW5M25vs+CvZNq+rs091Nux7PjprZvteaCMi8wLHmT0F31VMQhNYl3rWgoqPctIhcZi/9/1iq4AAoLioDD95RNr9UmiEpg0MYUVj15PCveu12i0jf5dPg7R6i5CA1h0xgN/qBz1yueUAsAAkfMzWRvmF+2Ds8gsluB'"
            },
            "19": 324,
            "21": "b'7OR\\x19U'",
            "24": [
                {
                    "1": 3,
                    "2": 394
                },
                {
                    "1": 4,
                    "2": 391
                },
                {
                    "1": 5,
                    "2": 192
                },
                {
                    "1": 29,
                    "2": 204
                },
                {
                    "1": 22,
                    "2": 120
                },
                {
                    "1": 14,
                    "2": 175
                },
                {
                    "1": 21
                }
            ],
            "27": "a_6534489873065906362",
            "30": "https://dl-sg-production.freefiremobile.com/D5A73B5E05EC88BB7181_7104104913_107_1767710870_0"
        }
    }

    return create_packet(encode_protobuf(fields), '0524', key, iv)


def start_game(account_id, key, iv):
    fields = {
        1: 9,
        2: {
            1: account_id,
        },
    }

    return create_packet(encode_protobuf(fields), '0524', key, iv)


def send_chat(sender_uid, chat_id, chat_type, message, chat_key, key, iv, account_id):
    fields = {
        1: int(account_id),
        2: int(chat_id),
        3: int(chat_type),
        4: str(message) if message else None,
        5: int(datetime.now().timestamp()),
        8: str(chat_key) if chat_key else None,
        9: {
            1: "MARUF-PVP",
            2: 902037031,
            3: 901037021,
            4: 312,
            5: 827001005,
            8: "MARUF-PVP",
            10: 1,
            11: 554,
            13: {1: 2},
            14: {1: int(account_id), 2: 8, 3: b"\x01\x06\x02"},
            18: {1: int(account_id), 3: 6, 4: ""}
        },
        10: "en",
        13: {
            1: "https://lh3.googleusercontent.com/a/ACg8ocKUtmlPUNJL7Tk9jW7Unh4Y1UGAPQcVWEV9mxVsPibjK-9ngw=s96-c",
            2: 1, 3: 1
        },
        14: {1: {1: 1, 2: 4, 3: 15, 4: 1, 5: int(datetime.now().timestamp()), 6: "BD"}}
    }
    proto = create_proto(fields).hex()
    proto = "080112" + encrypt_chat_packet(len(proto) // 2, Tp='msg') + proto
    return create_packet(proto, "1224", key, iv)


def encrypt_chat_packet(H, Tp):
    e, H = [], int(H)
    while H:
        e.append((H & 0x7F) | (0x80 if H > 0x7F else 0))
        H >>= 7
    return bytes(e).hex() if Tp == 'msg' else None


def create_vr(n):
    if n < 0:
        return b''
    out = []
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            b |= 0x80
        out.append(b)
        if not n:
            break
    return bytes(out)


def create_variant(field, value):
    return create_vr((field << 3) | 0) + create_vr(value)


def create_length(field, value):
    header = (field << 3) | 2
    encoded = value.encode() if isinstance(value, str) else value
    return create_vr(header) + create_vr(len(encoded)) + encoded


def create_proto(fields):
    out = bytearray()
    for field, value in fields.items():
        if isinstance(field, str):
            field = int(field)
        if isinstance(value, dict):
            out.extend(create_length(field, create_proto(value)))
        elif isinstance(value, int):
            out.extend(create_variant(field, value))
        elif isinstance(value, (str, bytes)):
            out.extend(create_length(field, value))
    return bytes(out)


MODE_NAMES = {1: "Battle Royale", 15: "Clash Squad", 43: "Lone Wolf", 62: "Social Island", 23: "Training Ground"}
BR_TYPE = {1: "Normal", 2: "Ranked"}
CS_TYPE = {1: "Normal", 6: "Ranked"}
LW_TYPE = {1: "Normal", 2: "Normal", 5: "Normal"}


async def process_0300(json_data, account_id, region, game_version, stronghold_raw, shared=None):
    if not isinstance(json_data, dict):
        return
    f4 = json_data.get(4)
    f5 = json_data.get(5) if isinstance(json_data.get(5), dict) else None
    if not f5:
        return

    if f4 == 11:
        try:
            if shared is not None and not shared.get("queued"):
                shared["queued"] = True
                mode_id  = f5.get(2)
                sub_type = f5.get(5)
                mode_name = MODE_NAMES.get(mode_id, f"Unknown ({mode_id})")
                if mode_id == 1:
                    sub = BR_TYPE.get(sub_type, f"type={sub_type}")
                elif mode_id == 15:
                    sub = CS_TYPE.get(sub_type, f"type={sub_type}")
                elif mode_id == 43:
                    sub = LW_TYPE.get(sub_type, f"type={sub_type}")
                else:
                    sub = f"type={sub_type}"
                ui_log("QUEUE", f"Searching match  ·  {mode_name} ({sub})  ·  map {f5.get(1)}", Fore.BLUE, Fore.CYAN)
        except Exception:
            pass
        return

    if f4 == 5:
        try:
            if shared is not None:
                mid = f5.get(1)
                seen = shared.setdefault("seen_matches", set())
                if mid is None or mid not in seen:
                    if mid is not None:
                        seen.add(mid)
                    shared["match_no"] = shared.get("match_no", 0) + 1
                    shared["queued"] = False
                    mode_val = f5.get(7)
                    mtype    = f5.get(8)
                    short    = {1: "BR", 15: "CS", 43: "LW"}.get(mode_val)
                    tmap     = {1: BR_TYPE, 15: CS_TYPE, 43: LW_TYPE}.get(mode_val, {})
                    tlabel   = "RANK" if tmap.get(mtype) == "Ranked" else "NORMAL"
                    mode_txt = f"{short} {tlabel}" if short else f"{MODE_NAMES.get(mode_val, 'Unknown')} ({mode_val})"
                    print(ui_box(f"⚔ MATCH #{shared['match_no']} FOUND", [
                        ("Mode",     mode_txt, Fore.MAGENTA),
                        ("Map ID",   f5.get(6),  Fore.YELLOW),
                        ("Match ID", mid,        Fore.GREEN),
                        ("Server",   f5.get(2),  Fore.CYAN),
                        ("Type",     f5.get(8),  Fore.YELLOW),
                    ], Fore.GREEN), flush=True)
                    ev = shared.get("match_found_event")
                    if ev is not None and not ev.is_set():
                        ev.set()
            _spawn_match(json_data, account_id, region, game_version, stronghold_raw, shared)
        except Exception:
            pass
        return


async def process_0500(json_data, account_id, game_version, region, key, iv, chat_writer, online_writer, shared=None):
    if not isinstance(json_data, dict):
        return
    f1 = json_data.get(1)
    f2 = json_data.get(2)
    f4 = json_data.get(4)
    f5 = json_data.get(5) if isinstance(json_data.get(5), dict) else None

    if f1 != account_id:
        return

    if f2 == 5 and f4 == 3 and f5:
        owner_uid   = f5.get(1)
        f2_inner    = f5.get(2) if isinstance(f5.get(2), dict) else {}
        inviter_uid = f2_inner.get(1)
        group_id    = f5.get(8)
        if not isinstance(inviter_uid, int) or inviter_uid <= 0:
            inviter_uid = owner_uid
        if not isinstance(owner_uid, int) or owner_uid <= 0:
            return
        accept_now = accept_all_team_invite or (owner_uid in admin_uids) or (inviter_uid in admin_uids)
        if accept_now and isinstance(group_id, str) and group_id:
            pkt = accept_group_invite(owner_uid, group_id, game_version, region, key, iv)
            await send_packet(pkt, 'online', chat_writer=chat_writer, online_writer=online_writer)
        return

    if f2 == 5 and f4 in (6, 58) and f5:
        members_raw = f5.get(6)
        members = members_raw if isinstance(members_raw, list) else ([members_raw] if isinstance(members_raw, dict) else [])

        if f4 == 6 and shared is not None:
            leader_uid  = shared.get("leader_uid")
            id_map      = shared.get("account_id_map", {})
            all_real_ids   = set(id_map.values())
            leader_real_id = id_map.get(leader_uid)
            expected = len(all_real_ids) - 1

            joined_bots = sum(
                1 for m in members
                if isinstance(m, dict)
                and m.get(1) in all_real_ids
                and m.get(1) != leader_real_id
            )
            if joined_bots >= expected and not shared["all_joined"].is_set():
                shared["all_joined"].set()
        return


async def process_0600(json_data, account_id, jwt_token, server_url, release_version, chat_writer, online_writer):
    if not isinstance(json_data, dict):
        return
    f1 = json_data.get(1)
    f2 = json_data.get(2)
    f4 = json_data.get(4)
    f5 = json_data.get(5) if isinstance(json_data.get(5), dict) else None
    if not f5:
        return
    target_uid = f5.get(1)
    if not isinstance(target_uid, int) or target_uid <= 0:
        return
    if f1 != account_id:
        return
    if f2 != 6:
        return
    if f4 == 1 and auto_accept_friend:
        await accept_friend_request(target_uid, account_id, jwt_token, server_url, release_version)


def accept_group_invite(owner_uid, group_id, game_version, region, key, iv):
    fields = {
        "1": 4,
        "2": {
            "1": int(owner_uid),
            "3": int(owner_uid),
            "4": "b\"\\x01\\x07\\t\\n\\x0b\\x12\\x19\\x1a ')\"",
            "8": 1,
            "9": {
                "1": "08F9A33B6E779711020427022222000000800003007D002FA91B08810D9B1C44467625140001040c38e848dc0e748c3f6aa04d81000000ff0b0e0702cacfa16d",
                "2": 321,
                "3": "b'\\x7fXY]\\x12\\x03\\x03L\\x02RR\\x0c\\x01\\x07\\x0bR\\x05US\\t\\n\\t\\x0c\\x04\\x03\\x00\\x06\\x03\\x04\\t\\x05\\x06\\x01\\r\\x04V\\x0cU\\x01V\\x13\\x01\\x02L|\\\\ELH\\x1a\\x03\\x1c\\x01\\x1a\\x13\\x08\\x03I\\x08W|q\\x03_kAc~\\x7fjHDqf^zt\\x0fw\\rmz\\x00z}\\r\\x10\\x01E{XjPtP}J|d~vSYutJ[~R_[[TYbE\\x0e\\x13V\\\\^M\\x1efp\\x1cuC@\\x01OgkfE\\x08BFVJ\\\\Fg\\x12K}@F\\x0bj\\x7fxXEk\\x1eC\\x00\\x0c\\x11\\x02\\x03L|qWCgB~QK@Jw\\x01Nb\\x02K~~ii\\x7fF\\x08RZ\\x05\\x12\\nOD\\x07c\\x1fRbg\\x17k\\x0bwCjYCRC|SH\\x19}\\x1b_KCx\\x0c\\x16\\nM\\x1dkbSBvCEswS\\x00ctk~\\x7fpfl\\x05zDEif\\r\\x1a\\x08I~hF\\\\gEGc\\\\fKE\\x07rtgD_Z\\x05L~z\\x7fY_\\r\\x10\\x01\\x01MQ\\x7frq\\x1cv\\x04\\x04I|\\x1aGKUkQ\\t^cgzgGb\\x03\\x07\\r\\x13\\x00Lq\\x1a\\x04\\\\ba\\x02tF\\x18\\x02_\\x05]n\\x04SF\\x1b_\\x00w\\x12w\\x1eo\\x01\\x0f\\x10\\x04LUI~PBrhs\\x02ai\\x06Bhhs\\rbFP\\x1fCI\\x07~tp\\x05\\x12\\x00\\x03LAt\\x06\\x12P\\\\J\\x7fU\\x7fB[fdKC@\\t\\x06J}\\x03EZ\\x7fNp\\x08\\x1b\\x04N\\\\FCZx__^yCPF]\\x1bgwQAVr`E\\x1c\\tdiG\\x04'",
                "4": "~\\^\\",
                "6": 12,
                "7": "b'\\x1cgPjwR\\x05\\x14\\x1d'",
                "8": str(game_version),
                "9": 3,
                "10": 1,
                "11": "b'\\x03bbSQ6/nmEPfGAtV2KyoVlS7sx/7cAiIKre/M7Czc4CEaJINElctqfPSSjinULgPV1HU2kqxQ1e1ouLlVeOROgQUtzb5vaxFcPTh8HAcpC09us78pfa4RfRD2o2dOa/4F12Gq0yoN2kFEtCeorik/ekoFaJeFKe4BG8xeo89BB85UX4jCSzWtYvL3SCKTknJWlrsV12bYdv47BFSf/P3ViTVSQ+FFlcZHemFvC1vApoBY55XFLuZ5sE10Cnhc4BDyoRPxh3aAyUqbzV3xWGZTfiAnT2Kq6pIxPpXQjvVBoorKZZh/lFmVlu/grZIH/smIvVOS2F5raSznzMsZZbnuDqfvPAh28+YXFLWhVA2SSgpIuFGBayaQvSJfkP36cDpu5zJe4FvNBtjleDIPwyrZmt9waLpKmSarfdIJaoPyAEXERWc29j3iDtOWJ9GtACXOFG7aRZbSN7RI2DLZvTG3FeY2ZizAPGUHpUMc4ymMlAzLGSYFp8oro4eYfChXjjlEaCi4FnmCkO3a3iXB45FTxXR+nxU0RErieOiFb6DYWUn4QBWtR5I7g7GXQ/hcN/K14h7o6reiZtEF/BZfNAHfqrpFr3MfLslhd/lC+zvAQq2wgUi7YOuDxanPfFVmvYPX/7f7uNrWzJsFz+A+KkGmWZ44WWKH0KSQXe1GKSJyB1QqkRa6kCbsR50aCL/wOKchH6g='"
            },
            "10": str(group_id),
            "11": [
                {
                    "1": "IDC1",
                    "2": 46,
                    "3": str(region)
                },
                {
                    "1": "IDC2",
                    "2": 61,
                    "3": str(region)
                },
                {
                    "1": "IDC3",
                    "2": 89,
                    "3": str(region)
                }
            ],
            "13": "en",
            "16": "b'7OR\\x19U'",
            "20": [
                {
                    "1": 3,
                    "2": 394
                },
                {
                    "1": 4,
                    "2": 391
                },
                {
                    "1": 5,
                    "2": 192
                },
                {
                    "1": 29,
                    "2": 204
                },
                {
                    "1": 22,
                    "2": 120
                },
                {
                    "1": 14,
                    "2": 175
                },
                {
                    "1": 21
                }
            ],
            "23": "a_6534489873065906362",
            "24": "https://dl-sg-production.freefiremobile.com/D5A73B5E05EC88BB7181_7104104913_107_1767710870_0",
            "27": {
                "1": 2,
                "2": 4
            }
        }
    }

    return create_packet(encode_protobuf(fields), '0524', key, iv)


def decode_packet(data):
    def _varint(data, offset):
        result, shift = 0, 0
        while offset < len(data):
            b = data[offset]; offset += 1
            result |= (b & 0x7F) << shift
            if not (b & 0x80):
                return result, offset
            shift += 7
            if shift > 70:
                return None, offset
        return None, offset

    def _printable(raw):
        try:
            s = raw.decode('utf-8')
        except:
            return False
        if not s:
            return False
        return sum(1 for c in s if c.isprintable() or c in '\n\r\t') / len(s) >= 0.9

    def _parse(data, depth=0):
        if not data or depth > 20:
            return None, 0
        result = {}
        offset = 0
        n = len(data)
        while offset < n:
            try:
                key, offset = _varint(data, offset)
                if key is None or key == 0:
                    return None, 0
                field, wire = key >> 3, key & 7
                if field == 0:
                    return None, 0
                if wire == 0:
                    val, offset = _varint(data, offset)
                    if val is None:
                        return None, 0
                elif wire == 1:
                    if offset + 8 > n:
                        return None, 0
                    val = struct.unpack('<Q', data[offset:offset+8])[0]
                    offset += 8
                elif wire == 2:
                    length, offset = _varint(data, offset)
                    if length is None or offset + length > n:
                        return None, 0
                    raw = data[offset:offset+length]
                    offset += length
                    if not raw:
                        val = ""
                    elif _printable(raw):
                        val = raw.decode('utf-8', errors='replace')
                    else:
                        nested, consumed = _parse(raw, depth+1)
                        val = nested if nested and consumed == len(raw) else raw.hex()
                elif wire == 5:
                    if offset + 4 > n:
                        return None, 0
                    val = struct.unpack('<I', data[offset:offset+4])[0]
                    offset += 4
                else:
                    return None, 0
                if field in result:
                    if not isinstance(result[field], list):
                        result[field] = [result[field]]
                    result[field].append(val)
                else:
                    result[field] = val
            except:
                return None, 0
        return (result, offset) if offset == n else (None, 0)

    try:
        data = bytes.fromhex(data.replace(" ", "")) if isinstance(data, str) else data
        if not data:
            return None
        if len(data) > 5:
            declared = int.from_bytes(data[2:5], 'big')
            if declared == len(data) - 5:
                data = data[5:]
        result, _ = _parse(data)
        return result
    except:
        return None


def create_packet(Pk, N, K, V):
    Pk = bytes.fromhex(Pk) if isinstance(Pk, str) else bytes(Pk)
    N  = bytes.fromhex(N)  if isinstance(N, str)  else bytes(N)
    K  = bytes.fromhex(K)  if isinstance(K, str) else K
    V  = bytes.fromhex(V)  if isinstance(V, str) else V
    ct = AES.new(K, AES.MODE_CBC, V).encrypt(pad(Pk, 16))
    return N + len(ct).to_bytes(4, 'big') + ct


def fix_num(x):
    s = str(x)
    if len(s) < 4:
        return s
    parts = [s[i:i+3] for i in range(0, len(s), 3)]
    return "🗿".join(parts)


async def _heartbeat(writer, tag, interval=10):
    try:
        while True:
            await asyncio.sleep(interval)
            if writer is None or writer.is_closing():
                break
            try:
                writer.write(bytes.fromhex("0219"))
                await writer.drain()
            except Exception as e:
                break
    except asyncio.CancelledError:
        pass


def build_auth_packet(account_id, jwt_token, timestamp, key, iv, typee):
    ct = AES.new(key, AES.MODE_CBC, iv).encrypt(pad(jwt_token.encode(), AES.block_size))
    header = bytes.fromhex('7724') + int(account_id).to_bytes(8, 'big') + int(timestamp).to_bytes(4, 'big')
    if typee == 'online':
        header += b'\x00\x00\x00\x00'
    header += len(ct).to_bytes(4, 'big')
    return (header + ct).hex()


async def send_packet(packet, packet_type, chat_writer=None, online_writer=None):
    if packet_type == 'chat':
        if chat_writer is None or chat_writer.is_closing():
            return None
        try:
            chat_writer.write(packet)
            await chat_writer.drain()
            return True
        except Exception as e:
            return None
    elif packet_type == 'online':
        if online_writer is None or online_writer.is_closing():
            return None
        try:
            online_writer.write(packet)
            await online_writer.drain()
            return True
        except Exception as e:
            return None
    else:
        return None


async def tcp_chat(ip, port, auth_packet, key, iv, ready_event,
                   account_id, region, game_version, release_version,
                   server_url, jwt_token, writers):
    while True:
        try:
            reader, writer = await asyncio.open_connection(ip, int(port))
            writers['chat'] = writer

            writer.write(auth_packet)
            await writer.drain()
            if not ready_event.is_set():
                ready_event.set()

            hb_task = asyncio.create_task(_heartbeat(writer, f"CHAT:{account_id}"))

            while True:
                try:
                    header = await reader.readexactly(5)
                    length = int.from_bytes(header[1:5], 'big')
                    body   = await reader.readexactly(length) if length else b''
                except asyncio.IncompleteReadError:
                    break
                data    = header + body
                hex_str = data.hex()

                decoded = decode_packet(data)

                if hex_str.startswith("1200") and decoded:
                    try:
                        f5 = decoded.get(5)
                        if not isinstance(f5, dict):
                            continue

                        sender_uid = f5.get(1)
                        chat_id    = f5.get(2)
                        chat_type  = f5.get(3)
                        message    = f5.get(4, "")
                        key_msg    = f5.get(8, "")

                        f9          = f5.get(9) if isinstance(f5.get(9), dict) else {}
                        sender_name = f9.get(1, "Unknown")

                        if not isinstance(sender_uid, int) or sender_uid <= 0:
                            continue
                        if sender_uid == account_id:
                            continue

                        msg_text = message.strip() if isinstance(message, str) else ""
                        key_text = (key_msg.decode("utf-8", errors="ignore").strip()
                                    if isinstance(key_msg, bytes) else
                                    key_msg.strip() if isinstance(key_msg, str) else "")

                        if msg_text or key_text:
                            reply_id   = sender_uid if chat_type == 2 else chat_id
                            reply_text = "[B][C][FF0000]IM MARUF TCP BOT! TG, TT, YT: @always_maruf"
                            pkt = send_chat(sender_uid, reply_id, chat_type, reply_text,
                                            None, key, iv, account_id)
                            await send_packet(pkt, 'chat',
                                              chat_writer=writers.get('chat'),
                                              online_writer=writers.get('online'))

                            if msg_text.lower().startswith("/cs"):
                                pkt = create_team_cs_rank(region, game_version, key, iv)
                                await send_packet(pkt, 'online',
                                                  chat_writer=writers.get('chat'),
                                                  online_writer=writers.get('online'))

                            if msg_text.lower().startswith("/st"):
                                pkt = start_game(account_id, key, iv)
                                await send_packet(pkt, 'online',
                                                  chat_writer=writers.get('chat'),
                                                  online_writer=writers.get('online'))

                            if msg_text.lower().startswith("/br"):
                                pkt = create_team_br_rank(region, game_version, key, iv)
                                await send_packet(pkt, 'online',
                                                  chat_writer=writers.get('chat'),
                                                  online_writer=writers.get('online'))

                            if msg_text.lower().startswith("/inv"):
                                parts = msg_text.strip().split()
                                target_uid = int(parts[1]) if len(parts) >= 2 else sender_uid
                                pkt = invite_player_in_team(target_uid, key, iv, region)
                                await send_packet(pkt, 'online',
                                                  chat_writer=writers.get('chat'),
                                                  online_writer=writers.get('online'))

                            if msg_text.lower().startswith("/lw"):
                                pkt = start_solo_lw(account_id, region, game_version, key, iv)
                                await send_packet(pkt, 'online',
                                                  chat_writer=writers.get('chat'),
                                                  online_writer=writers.get('online'))

                            if msg_text.lower().startswith("/exit"):
                                pkt = exit_game(key, iv)
                                await send_packet(pkt, 'online',
                                                  chat_writer=writers.get('chat'),
                                                  online_writer=writers.get('online'))

                    except Exception as e:
                        pass

            hb_task.cancel()
            try:
                await hb_task
            except asyncio.CancelledError:
                pass

        except Exception as e:
            writers['chat'] = None
            await asyncio.sleep(1)


async def tcp_online(ip, port, auth_packet, key, iv,
                     account_id, region, game_version, release_version,
                     server_url, jwt_token, stronghold_raw, writers, shared=None, acc_info=None):
    cycle_done = None
    if shared is not None:
        cycle_done = shared["cycle_done"].setdefault(account_id, asyncio.Event())

    after_match = False          # match এর পর reconnect চলছে কিনা

    while True:
        writer = None
        hb_task = None
        try:
            # connect এ timeout, যাতে কখনো আটকে না থাকে
            reader, writer = await asyncio.wait_for(
                asyncio.open_connection(ip, int(port)), timeout=5
            )
            writers['online'] = writer
            after_match = False

            if acc_info:
                print(acc_info, flush=True)
                acc_info = None

            writer.write(auth_packet)
            await writer.drain()

            hb_task = asyncio.create_task(_heartbeat(writer, f"ONLINE:{account_id}"))

            if cycle_done is not None:
                cycle_done.set()

            while True:
                try:
                    header = await reader.readexactly(5)
                    length = int.from_bytes(header[1:5], 'big')
                    body   = await reader.readexactly(length) if length else b''
                except asyncio.IncompleteReadError:
                    break
                data = header + body

                decoded = decode_packet(data)

                cw = writers.get('chat')
                ow = writers.get('online')

                if data.startswith(bytes.fromhex("0600")):
                    await process_0600(decoded, account_id, jwt_token, server_url,
                                       release_version, cw, ow)

                if data.startswith(bytes.fromhex("0500")):
                    await process_0500(decoded, account_id, game_version, region,
                                       key, iv, cw, ow, shared)

                if data.startswith(bytes.fromhex("0300")):
                    is_match = (isinstance(decoded, dict)
                                and decoded.get(4) == 5
                                and isinstance(decoded.get(5), dict))

                    if not is_match:
                        await process_0300(decoded, account_id, region,
                                           game_version, stronghold_raw, shared)
                        continue

                    # ---------- MATCH FOUND ----------
                    loop = asyncio.get_running_loop()
                    t0 = loop.time()

                    if cycle_done is not None:
                        cycle_done.clear()

                    # 1) আগে tcp_online close (abort = সাথে সাথে, কোনো wait নেই)
                    writers['online'] = None
                    if hb_task:
                        hb_task.cancel()
                    try:
                        writer.transport.abort()
                    except Exception:
                        try:
                            writer.close()
                        except Exception:
                            pass

                    # 2) process_0300 call (UDP match background task বানায়)
                    t_call = loop.time()
                    try:
                        await asyncio.wait_for(
                            process_0300(decoded, account_id, region,
                                         game_version, stronghold_raw, shared),
                            timeout=2
                        )
                    except Exception as e:
                        pass

                    # 3) process_0300 call থেকে ঠিক 3 সেকেন্ড পর reconnect
                    left = 3.0 - (loop.time() - t_call)
                    if left > 0:
                        await asyncio.sleep(left)

                    after_match = True
                    break      # সোজা উপরে গিয়ে reconnect

        except asyncio.CancelledError:
            raise
        except Exception as e:
            writers['online'] = None
            # match এর পরের reconnect fail করলে দ্রুত retry
            await asyncio.sleep(0.3 if after_match else 1)
        finally:
            if hb_task:
                hb_task.cancel()
            if writer is not None:
                try:
                    writer.transport.abort()
                except Exception:
                    pass


def decode_protobuf(data, raw_fields=None):
    if not isinstance(data, (bytes, bytearray)):
        return {}
    if raw_fields is None:
        raw_fields = ()
    result = {}
    pos = 0
    n = len(data)
    try:
        while pos < n:
            tag = 0; shift = 0; vb = 0
            while pos < n:
                b = data[pos]; pos += 1; vb += 1
                tag |= (b & 0x7F) << shift; shift += 7
                if not (b & 0x80): break
                if vb >= 10: return result
            else:
                return result
            field_num = tag >> 3; wire = tag & 0x07
            if field_num == 0: break
            if wire == 0:
                val = 0; shift = 0; vb = 0
                while pos < n:
                    b = data[pos]; pos += 1; vb += 1
                    val |= (b & 0x7F) << shift; shift += 7
                    if not (b & 0x80): break
                    if vb >= 10: return result
                else:
                    return result
                value = val
            elif wire == 1:
                if pos + 8 > n: return result
                raw8 = data[pos:pos+8]; pos += 8
                f = struct.unpack('<d', raw8)[0]
                value = struct.unpack('<Q', raw8)[0] if (f != f or abs(f) == float('inf')) else f
            elif wire == 2:
                ln = 0; shift = 0; vb = 0
                while pos < n:
                    b = data[pos]; pos += 1; vb += 1
                    ln |= (b & 0x7F) << shift; shift += 7
                    if not (b & 0x80): break
                    if vb >= 10: return result
                else:
                    return result
                if pos + ln > n: return result
                raw = bytes(data[pos:pos+ln]); pos += ln
                if field_num in raw_fields:
                    value = raw
                elif ln == 0:
                    value = ""
                else:
                    nested = decode_protobuf(raw, raw_fields) if len(raw) >= 4 else {}
                    value = raw
                    if nested:
                        enc = bytearray(); enc_ok = True
                        enc_stack = []
                        for ek, ev in nested.items():
                            enc_stack.append((int(ek), ev))
                        while enc_stack:
                            if not enc_ok: break
                            ek, ev = enc_stack.pop(0)
                            evs = ev if isinstance(ev, list) else [ev]
                            for item in evs:
                                if isinstance(item, bool): item = int(item)
                                if isinstance(item, int):
                                    tv = (ek << 3) | 0
                                    if tv < 0: tv &= 0xFFFFFFFFFFFFFFFF
                                    while True:
                                        tb = tv & 0x7F; tv >>= 7
                                        enc.append(tb | (0x80 if tv else 0))
                                        if not tv: break
                                    uv = item
                                    if uv < 0: uv &= 0xFFFFFFFFFFFFFFFF
                                    while True:
                                        ub = uv & 0x7F; uv >>= 7
                                        enc.append(ub | (0x80 if uv else 0))
                                        if not uv: break
                                elif isinstance(item, str):
                                    bb = item.encode('utf-8')
                                    tv = (ek << 3) | 2
                                    while True:
                                        tb = tv & 0x7F; tv >>= 7
                                        enc.append(tb | (0x80 if tv else 0))
                                        if not tv: break
                                    lv = len(bb)
                                    while True:
                                        lb = lv & 0x7F; lv >>= 7
                                        enc.append(lb | (0x80 if lv else 0))
                                        if not lv: break
                                    enc.extend(bb)
                                elif isinstance(item, (bytes, bytearray)):
                                    tv = (ek << 3) | 2
                                    while True:
                                        tb = tv & 0x7F; tv >>= 7
                                        enc.append(tb | (0x80 if tv else 0))
                                        if not tv: break
                                    lv = len(item)
                                    while True:
                                        lb = lv & 0x7F; lv >>= 7
                                        enc.append(lb | (0x80 if lv else 0))
                                        if not lv: break
                                    enc.extend(item)
                                elif isinstance(item, dict):
                                    sub = bytearray(); sub_ok = True
                                    sub_stack = []
                                    for sk, sv in item.items():
                                        sub_stack.append((int(sk), sv))
                                    while sub_stack:
                                        if not sub_ok: break
                                        sk, sv = sub_stack.pop(0)
                                        svs = sv if isinstance(sv, list) else [sv]
                                        for si in svs:
                                            if isinstance(si, bool): si = int(si)
                                            if isinstance(si, int):
                                                tv = (sk << 3) | 0
                                                while True:
                                                    tb = tv & 0x7F; tv >>= 7
                                                    sub.append(tb | (0x80 if tv else 0))
                                                    if not tv: break
                                                uv = si
                                                if uv < 0: uv &= 0xFFFFFFFFFFFFFFFF
                                                while True:
                                                    ub = uv & 0x7F; uv >>= 7
                                                    sub.append(ub | (0x80 if uv else 0))
                                                    if not uv: break
                                            elif isinstance(si, str):
                                                bb = si.encode('utf-8')
                                                tv = (sk << 3) | 2
                                                while True:
                                                    tb = tv & 0x7F; tv >>= 7
                                                    sub.append(tb | (0x80 if tv else 0))
                                                    if not tv: break
                                                lv = len(bb)
                                                while True:
                                                    lb = lv & 0x7F; lv >>= 7
                                                    sub.append(lb | (0x80 if lv else 0))
                                                    if not lv: break
                                                sub.extend(bb)
                                            elif isinstance(si, (bytes, bytearray)):
                                                tv = (sk << 3) | 2
                                                while True:
                                                    tb = tv & 0x7F; tv >>= 7
                                                    sub.append(tb | (0x80 if tv else 0))
                                                    if not tv: break
                                                lv = len(si)
                                                while True:
                                                    lb = lv & 0x7F; lv >>= 7
                                                    sub.append(lb | (0x80 if lv else 0))
                                                    if not lv: break
                                                sub.extend(si)
                                            else:
                                                sub_ok = False; break
                                        if not sub_ok: break
                                    if not sub_ok:
                                        enc_ok = False; break
                                    tv = (ek << 3) | 2
                                    while True:
                                        tb = tv & 0x7F; tv >>= 7
                                        enc.append(tb | (0x80 if tv else 0))
                                        if not tv: break
                                    lv = len(sub)
                                    while True:
                                        lb = lv & 0x7F; lv >>= 7
                                        enc.append(lb | (0x80 if lv else 0))
                                        if not lv: break
                                    enc.extend(sub)
                                else:
                                    enc_ok = False; break
                            if not enc_ok: break
                        if enc_ok and bytes(enc) == raw:
                            value = nested
                        else:
                            try:
                                s = raw.decode('utf-8')
                                ok = all(ord(c) >= 0x80 or 0x20 <= ord(c) <= 0x7E or c in '\t\n\r' for c in s)
                                value = s if ok else raw
                            except Exception:
                                value = raw
                    else:
                        try:
                            s = raw.decode('utf-8')
                            ok = all(ord(c) >= 0x80 or 0x20 <= ord(c) <= 0x7E or c in '\t\n\r' for c in s)
                            value = s if ok else raw
                        except Exception:
                            value = raw
            elif wire == 5:
                if pos + 4 > n: return result
                raw4 = data[pos:pos+4]; pos += 4
                f = struct.unpack('<f', raw4)[0]
                value = struct.unpack('<I', raw4)[0] if (f != f or abs(f) == float('inf')) else f
            else:
                break
            if field_num in result:
                if isinstance(result[field_num], list):
                    result[field_num].append(value)
                else:
                    result[field_num] = [result[field_num], value]
            else:
                result[field_num] = value
    except RecursionError:
        return {}
    except Exception:
        return result
    return result


def encode_protobuf(data):
    if not isinstance(data, dict):
        return b""
    out = bytearray()
    try:
        for k, v in data.items():
            f = int(k)
            items = v if isinstance(v, list) else [v]
            for item in items:
                if isinstance(item, str) and len(item) >= 3 and item[0] == 'b' and item[1] in ("'", '"') and item[-1] == item[1]:
                    try:
                        _tv = ast.literal_eval(item)
                        if isinstance(_tv, (bytes, bytearray)):
                            item = bytes(_tv)
                    except Exception:
                        pass
                if isinstance(item, bool):
                    item = int(item)
                if isinstance(item, int):
                    tv = (f << 3) | 0
                    if tv < 0:
                        tv &= 0xFFFFFFFFFFFFFFFF
                    while True:
                        tb = tv & 0x7F
                        tv >>= 7
                        out.append(tb | (0x80 if tv else 0))
                        if not tv:
                            break
                    uv = item
                    if uv < 0:
                        uv &= 0xFFFFFFFFFFFFFFFF
                    while True:
                        ub = uv & 0x7F
                        uv >>= 7
                        out.append(ub | (0x80 if uv else 0))
                        if not uv:
                            break
                elif isinstance(item, float):
                    tv = (f << 3) | 5
                    while True:
                        tb = tv & 0x7F
                        tv >>= 7
                        out.append(tb | (0x80 if tv else 0))
                        if not tv:
                            break
                    out.extend(struct.pack('<f', item))
                elif isinstance(item, str):
                    bb = item.encode('utf-8')
                    tv = (f << 3) | 2
                    while True:
                        tb = tv & 0x7F
                        tv >>= 7
                        out.append(tb | (0x80 if tv else 0))
                        if not tv:
                            break
                    lv = len(bb)
                    while True:
                        lb = lv & 0x7F
                        lv >>= 7
                        out.append(lb | (0x80 if lv else 0))
                        if not lv:
                            break
                    out.extend(bb)
                elif isinstance(item, (bytes, bytearray)):
                    tv = (f << 3) | 2
                    while True:
                        tb = tv & 0x7F
                        tv >>= 7
                        out.append(tb | (0x80 if tv else 0))
                        if not tv:
                            break
                    lv = len(item)
                    while True:
                        lb = lv & 0x7F
                        lv >>= 7
                        out.append(lb | (0x80 if lv else 0))
                        if not lv:
                            break
                    out.extend(item)
                elif isinstance(item, dict):
                    sub = bytearray()
                    for sk, sv in item.items():
                        sf = int(sk)
                        svs = sv if isinstance(sv, list) else [sv]
                        for si in svs:
                            if isinstance(si, str) and len(si) >= 3 and si[0] == 'b' and si[1] in ("'", '"') and si[-1] == si[1]:
                                try:
                                    _tv = ast.literal_eval(si)
                                    if isinstance(_tv, (bytes, bytearray)):
                                        si = bytes(_tv)
                                except Exception:
                                    pass
                            if isinstance(si, bool):
                                si = int(si)
                            if isinstance(si, int):
                                tv = (sf << 3) | 0
                                if tv < 0:
                                    tv &= 0xFFFFFFFFFFFFFFFF
                                while True:
                                    tb = tv & 0x7F
                                    tv >>= 7
                                    sub.append(tb | (0x80 if tv else 0))
                                    if not tv:
                                        break
                                uv = si
                                if uv < 0:
                                    uv &= 0xFFFFFFFFFFFFFFFF
                                while True:
                                    ub = uv & 0x7F
                                    uv >>= 7
                                    sub.append(ub | (0x80 if uv else 0))
                                    if not uv:
                                        break
                            elif isinstance(si, float):
                                tv = (sf << 3) | 5
                                while True:
                                    tb = tv & 0x7F
                                    tv >>= 7
                                    sub.append(tb | (0x80 if tv else 0))
                                    if not tv:
                                        break
                                sub.extend(struct.pack('<f', si))
                            elif isinstance(si, str):
                                bb = si.encode('utf-8')
                                tv = (sf << 3) | 2
                                while True:
                                    tb = tv & 0x7F
                                    tv >>= 7
                                    sub.append(tb | (0x80 if tv else 0))
                                    if not tv:
                                        break
                                lv = len(bb)
                                while True:
                                    lb = lv & 0x7F
                                    lv >>= 7
                                    sub.append(lb | (0x80 if lv else 0))
                                    if not lv:
                                        break
                                sub.extend(bb)
                            elif isinstance(si, (bytes, bytearray)):
                                tv = (sf << 3) | 2
                                while True:
                                    tb = tv & 0x7F
                                    tv >>= 7
                                    sub.append(tb | (0x80 if tv else 0))
                                    if not tv:
                                        break
                                lv = len(si)
                                while True:
                                    lb = lv & 0x7F
                                    lv >>= 7
                                    sub.append(lb | (0x80 if lv else 0))
                                    if not lv:
                                        break
                                sub.extend(si)
                            elif isinstance(si, dict):
                                subsub = encode_protobuf(si)
                                tv = (sf << 3) | 2
                                while True:
                                    tb = tv & 0x7F
                                    tv >>= 7
                                    sub.append(tb | (0x80 if tv else 0))
                                    if not tv:
                                        break
                                lv = len(subsub)
                                while True:
                                    lb = lv & 0x7F
                                    lv >>= 7
                                    sub.append(lb | (0x80 if lv else 0))
                                    if not lv:
                                        break
                                sub.extend(subsub)
                    tv = (f << 3) | 2
                    while True:
                        tb = tv & 0x7F
                        tv >>= 7
                        out.append(tb | (0x80 if tv else 0))
                        if not tv:
                            break
                    lv = len(sub)
                    while True:
                        lb = lv & 0x7F
                        lv >>= 7
                        out.append(lb | (0x80 if lv else 0))
                        if not lv:
                            break
                    out.extend(sub)
    except Exception:
        return bytes(out)
    return bytes(out)


def encrypt_aes(data):
    return AES.new(aes_key, AES.MODE_CBC, aes_iv).encrypt(pad(data, 16))


async def update():
    try:
        game_version = '1.132.1' #play_scraper("com.dts.freefireth").get('version')

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        url = f'{version_url}/live/ver.php?version={game_version}&lang=en&device=android&channel=android&appsttore=googleplay&region=BD&whitelist_version=1.3.0&whitelist_sp_version=1.0.0&device_name=google%20G011A&device_CPU=ARMv7%20VFPv3%20NEON%20VMH&device_GPU=Adreno%20(TM)%20640&device_mem=1993'
        
        headers = {
            "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
            "Content-Type": "application/x-www-form-urlencoded",
            "Accept": "*/*",
            "X-GA-SV": str(int(time.time())),
            "X-Unity-Version": "2018.4.12f1",
        }

        timeout = aiohttp.ClientTimeout(total=5)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.get(url, headers=headers, ssl=ssl_context) as response:
                text_data = await response.text()
                json_data = json.loads(text_data)

                release_version = json_data.get('latest_release_version', None)
                login_url = json_data.get('server_url', None)
                game_version = json_data.get('remote_version', game_version)

                gop_url_raw = json_data.get('gop_url', '')
                gop_urls = [u.strip() for u in gop_url_raw.split(';') if u.strip()]
                gop_url_1 = gop_urls[0] if len(gop_urls) > 0 else "https://ffmconnect.ppmainecoonghj.com"
                gop_url_2 = gop_urls[1] if len(gop_urls) > 1 else "https://ffmmsdk.ppmainecoonghj.com"

                vercfg_sign = json_data.get('vercfg_sign', None)

                cdn_url = json_data.get('cdn_url', '')
                abhotupdate_cdn_url = json_data.get('abhotupdate_cdn_url', '')
                field_106 = f'{cdn_url}|{abhotupdate_cdn_url}|ac2c27398b1d5d95a4b6b6e04fa94066'


                return game_version, release_version, login_url, gop_url_1, gop_url_2, vercfg_sign, field_106

    except asyncio.TimeoutError:
        return None, None, None, None, None, None, None 
    except Exception as e:
        return None, None, None, None, None, None, None 


async def token_grant(uid, password, gop_url, game_version):
    try:
        gop_url = gop_url.rstrip("/")
        url  = f"{gop_url}/api/v2/oauth/guest/token:grant"
        host = gop_url.replace("https://", "").replace("http://", "").split("/")[0]
        ua_ver = game_version

        data = {
            "uid": int(uid),
            "password": str(password),
            "client_id": 100067,
            "client_secret": "2ee44819e9b4598845141067b281621874d0d5d7af9d8f7e00c1e54715b7d1e3",
            "client_type": 2,
            "response_type": "token"
        }

        headers = {
            "User-Agent": f"GarenaMSDK/4.0.42(SM-E135F ;Android 14;en;GB;app {ua_ver} 2019118332;)",
            "Content-Type": "application/json; charset=utf-8",
            "Accept": "application/json",
            "Cookie": "datadome=r_6Nar6zkzjU9DZ80_BcBzTGD1sLITCVeLbgwXdYLmz9SW~xsbeOJvtqxJvnAYLj9nub2EaOljgQZs5fCIyz_~Ys1xo1tiPPm05gkNHZuAEnAc9PI~N9NV6XN9TKPyAy",
        }

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        timeout = aiohttp.ClientTimeout(total=10)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(url, headers=headers, json=data, ssl=ssl_context) as response:
                text = await response.text()

                if response.status != 200:
                    return None, None, None

                json_data = json.loads(text)
                if json_data.get("code") != 0:
                    return None, None, None

                d = json_data.get("data", {})
                access_token = d.get("access_token")
                open_id      = d.get("open_id")
                platform     = d.get("platform")


                return access_token, open_id, platform

    except asyncio.TimeoutError:
        return None, None, None
    except Exception as e:
        return None, None, None


def load_accounts(path="accounts.json"):
    try:
        if not os.path.exists(path):
            return []
        with open(path, "r", encoding="utf-8") as f:
            data = json.load(f)
        if isinstance(data, dict):
            data = [data]
        accounts = []
        for item in data:
            uid      = item.get("uid")
            password = item.get("password")
            if uid and password:
                accounts.append((int(uid), str(password)))
        return accounts
    except Exception as e:
        return []


async def get_payload(access_token, open_id, platform, version, field_106, vercfg_sign):
    device_id = f"Google|{uuid.uuid4()}"

    base = {
        "3":   str(datetime.now())[:-7],
        "4":   "free fire",
        "5":   1,
        "7":   str(version),
        "8":   "Android OS 14 / API-34 (UP1A.231005.007/E135FXXSEEZE2)",
        "9":   "Handheld",
        "10":  "Stay Home-Teletalk",
        "11":  "WIFI",
        "12":  1672,
        "13":  750,
        "14":  "338",
        "15":  "ARMv7 VFPv3 NEON | 2002 | 8",
        "16":  3702,
        "17":  "Mali-G52",
        "18":  "OpenGL ES 3.2 v1.r38p1-01bet0-mbs2v41_0.6d20ec041e51b2f2d25dfc265586ebe8",
        "19":  device_id,
        "20":  "103.31.178.214",
        "21":  "en",
        "22":  str(open_id),
        "23":  str(platform),
        "24":  "Handheld",
        "25":  "samsung SM-E135F",
        "26":  "BD",
        "29":  str(access_token),
        "30":  1,
        "41":  "Stay Home-Teletalk",
        "42":  "WIFI",
        "57":  "7428b253defc164018c604a1ebbfebdf",
        "60":  52037,
        "61":  18051,
        "62":  3723,
        "63":  3,
        "64":  18179,
        "65":  52037,
        "66":  18179,
        "67":  52037,
        "73":  2,
        "74":  "/data/app/~~f9xTnTWXrGkeZB1JS0QkEA==/com.dts.freefireth-6nRjKl7PemImz8FAA9VXVw==/lib/arm",
        "76":  1,
        "77":  "b8e0cd5e295eee42f5860d3c86e483dd|/data/app/~~f9xTnTWXrGkeZB1JS0QkEA==/com.dts.freefireth-6nRjKl7PemImz8FAA9VXVw==/base.apk",
        "78":  3,
        "79":  1,
        "81":  "32",
        "83":  "2019121229",
        "85":  3,
        "86":  "OpenGLES2",
        "87":  8191,
        "88":  int(platform),
        "92":  16616,
        "93":  "android",
        "94":  "KqsHTykiTnBCQxxTsXMOs+ifvZqUqPvJMPvqqsJmo78GiUGYGGLj53qBNujYzYqpgnKwsKBv5J7JA5kJjidiUXMQo8ZKaRrpt0ZZSAMQ3V3Qll/S",
        "95":  111207,
        "96":  '{"cur_rate":null,"support_etc2":false}',
        "97":  1,
        "99":  str(platform),
        "100": str(platform),
        "102": "b'K\\x00EC\\x05\\r\\n\\x013'",
        "104": 21000,
        "105": 1,
        "106": field_106,
        "107": "1.7808b26c4b1c200c",
    }

    major = dict(base)
    major["99"] = str(platform)

    login_data = dict(base)
    login_data["90"]  = "P\u0101bna"
    login_data["91"]  = "E"
    login_data["99"]  = "0"
    login_data["103"] = 1

    proto1 = encode_protobuf(major)
    proto2 = encode_protobuf(login_data)

    return encrypt_aes(proto1), encrypt_aes(proto2)


def build_major_login_payload(open_id, access_token, device_id=None):
    # Captured IND client fields. MajorLogin and GetLoginData send the same
    # fields (only the timestamp differs), so both use this builder.
    return {
        "3": str(datetime.now())[:-7],
        "4": "free fire",
        "5": 4,
        "7": "2.133.21",
        "8": "Android OS 14 / API-34 (UP1A.231005.007/BDFTUZUH)",
        "9": "Handheld",
        "10": "airtel",
        "11": "CarrierDataNetwork",
        "12": 1440,
        "13": 3200,
        "14": "425",
        "15": "ARM64 FP ASIMD AES VMH | 2066 | 10",
        "16": 3949,
        "17": "Mali-G710",
        "18": "OpenGL ES 3.2 v1.r38p1-01eac0",
        "19": device_id or "Google|b8bfce91-b96b-4657-9185-cc4017cf6037",
        "20": "27.59.99.160",
        "21": "hi",
        "22": str(open_id),
        "23": "4",
        "24": "Handheld",
        "25": "samsung SM-G998B",
        "26": "IND",
        "29": str(access_token),
        "30": 1,
        "41": "airtel",
        "42": "CarrierDataNetwork",
        "57": "1ac4b80ecf0478a44203bf8fac6120f5",
        "60": 226646,
        "61": 121360,
        "62": 4402,
        "63": 980,
        "64": 121360,
        "65": 226646,
        "66": 121360,
        "67": 226646,
        "73": 2,
        "74": "/data/app/~~BdftuZUhKyiCERUV7PY6TA==/com.dts.freefiremax-com22605==/lib/arm64",
        "76": 2,
        "77": "36566d5825a0a999426222a3c5ab5e55|/data/app/~~BdftuZUhKyiCERUV7PY6TA==/com.dts.freefiremax-com70302==/base.apk",
        "78": 2,
        "79": 2,
        "81": "64",
        "83": "2019118527",
        "85": 3,
        "86": "OpenGLES3",
        "87": 8191,
        "88": 4,
        "92": 11753,
        "93": "android_max",
        "94": "6HzIMHpBzSzRdw5SjTXYZjC2ixN1EwRbjvt9Q9KblUozp49+AUHaAr7P",
        "95": 111207,
        "96": '{"cur_rate":[90,60],"support_etc2":false}',
        "97": 1,
        "99": "4",
        "100": "4",
        "104": 6753,
        "105": 1,
        "106": "https://dl-tata.freefireind.in/live/ABHotUpdates/|https://core-tata.freefireind.in/live/ABHotUpdates/|ac2c27398b1d5d95a4b6b6e04fa94066",
        "107": "1.1686d744a88f55b9",
    }

def encode_login_payload(open_id, access_token, device_id=None):
    return encrypt_aes(encode_protobuf(build_major_login_payload(open_id, access_token, device_id)))


async def major_login(payload, login_url, release_version):
    try:
        url = f"{login_url}MajorLogin"
        headers = {
            "Accept": "*/*",
            "Authorization": "Bearer ",
            "Content-Type": "application/x-www-form-urlencoded",
            "ReleaseVersion": str(release_version),
            "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
            "X-GA": "v1 1",
            "X-GA-SV": str(int(time.time())),
            "X-Unity-Version": "2018.4.12f1"
        }

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        timeout = aiohttp.ClientTimeout(total=5)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(url, headers=headers, data=payload, ssl=ssl_context) as response:
                content = await response.read()

                if response.status != 200:
                    return None

                decoded = decode_protobuf(content[64:], raw_fields={22, 23})

                if 1 in decoded and 8 in decoded:
                    return decoded

                return None

    except asyncio.TimeoutError:
        return None
    except Exception as e:
        return None


async def change_bio(bio_text, account_id, jwt_token, server_url, release_version):
    try:
        url = f"{server_url}/UpdateSocialBasicInfo"
        fields = {
            5: "",
            6: "",
            8: str(bio_text),
            9: 1,
            11: "",
            12: "",
            16: ""
        }
        proto_bytes = encode_protobuf(fields)
        payload = encrypt_aes(proto_bytes)

        headers = {
            "Accept": "*/*",
            "Authorization": f"Bearer {jwt_token}",
            "Content-Type": "application/x-www-form-urlencoded",
            "ReleaseVersion": str(release_version),
            "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
            "X-GA": "v1 1",
            "X-GA-SV": str(int(time.time())),
            "X-Unity-Version": "2018.4.12f1"
        }

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        timeout = aiohttp.ClientTimeout(total=10)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(url, headers=headers, data=payload, ssl=ssl_context) as response:
                content = await response.read()

                if response.status != 200:
                    return None

                decoded = decode_protobuf(content)
                return decoded

    except asyncio.TimeoutError:
        return None
    except Exception as e:
        return None


async def choose_emote(emote_id, account_id, jwt_token, server_url, release_version):
    try:
        url = f"{server_url}/ChooseEmote"
        fields = {
            "6": {
                "1": 1,
                "2": int(emote_id)
            }
        }
        proto_bytes = encode_protobuf(fields)
        payload = encrypt_aes(proto_bytes)

        headers = {
            "Accept": "*/*",
            "Authorization": f"Bearer {jwt_token}",
            "Content-Type": "application/x-www-form-urlencoded",
            "ReleaseVersion": str(release_version),
            "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
            "X-GA": "v1 1",
            "X-GA-SV": str(int(time.time())),
            "X-Unity-Version": "2018.4.12f1"
        }

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        timeout = aiohttp.ClientTimeout(total=10)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(url, headers=headers, data=payload, ssl=ssl_context) as response:
                content = await response.read()

                if response.status != 200:
                    return None

                decoded = decode_protobuf(content)
                return decoded

    except asyncio.TimeoutError:
        return None
    except Exception as e:
        return None


async def accept_friend_request(target_uid, account_id, jwt_token, server_url, release_version):
    try:
        url = f"{server_url}/ConfirmFriendRequest"
        fields = {
            "1": int(target_uid),
            "2": int(account_id)
        }
        proto_bytes = encode_protobuf(fields)
        payload = encrypt_aes(proto_bytes)
        headers = {
            "Accept": "*/*",
            "Authorization": f"Bearer {jwt_token}",
            "Content-Type": "application/x-www-form-urlencoded",
            "ReleaseVersion": str(release_version),
            "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
            "X-GA": "v1 1",
            "X-GA-SV": str(int(time.time())),
            "X-Unity-Version": "2018.4.12f1"
        }

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        timeout = aiohttp.ClientTimeout(total=5)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(url, headers=headers, data=payload, ssl=ssl_context) as response:
                if response.status == 200:
                    resp = await response.read()
                    decoded = decode_protobuf(resp)
                    return decoded
                return None
    except Exception as e:
        return None


async def get_login_data(payload, jwt_token, server_url, release_version):
    try:
        url = f"{server_url}/GetLoginData"
        headers = {
            "Accept": "*/*",
            "Authorization": f"Bearer {jwt_token}",
            "Content-Type": "application/x-www-form-urlencoded",
            "ReleaseVersion": str(release_version),
            "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
            "X-GA": "v1 1",
            "X-GA-SV": str(int(time.time())),
            "X-Unity-Version": "2018.4.12f1"
        }

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        timeout = aiohttp.ClientTimeout(total=5)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(url, headers=headers, data=payload, ssl=ssl_context) as response:
                content = await response.read()

                if response.status != 200:
                    try:
                        text = content.decode("utf-8", errors="replace")
                    except Exception:
                        text = repr(content)
                    ui_log("GLD_ERR", f"status={response.status}  url={url}", Fore.RED, Fore.RED)
                    ui_log("GLD_ERR", f"body={text[:500]}", Fore.RED, Fore.YELLOW)
                    return None

                decoded = decode_protobuf(content, raw_fields={44})
                return decoded

    except asyncio.TimeoutError:
        ui_log("GLD_ERR", f"timeout  url={url}", Fore.RED, Fore.RED)
        return None
    except Exception as e:
        ui_log("GLD_ERR", f"{type(e).__name__}: {e}", Fore.RED, Fore.RED)
        return None


async def give_account_newbie_roles(jwt_token, server_url, release_version):
    try:
        url = f"{server_url}/GiveAccountNewbieRoles"
        fields = {
            1: 3
        }
        proto_bytes = encode_protobuf(fields)
        payload = encrypt_aes(proto_bytes)

        headers = {
            "Accept": "*/*",
            "Authorization": f"Bearer {jwt_token}",
            "Content-Type": "application/x-www-form-urlencoded",
            "ReleaseVersion": str(release_version),
            "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
            "X-GA": "v1 1",
            "X-GA-SV": str(int(time.time())),
            "X-Unity-Version": "2018.4.12f1"
        }

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        timeout = aiohttp.ClientTimeout(total=10)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(url, headers=headers, data=payload, ssl=ssl_context) as response:
                content = await response.read()

                if response.status != 200:
                    return None

                decoded = decode_protobuf(content)
                return decoded

    except asyncio.TimeoutError:
        return None
    except Exception as e:
        return None


async def claim_avatar_proficiency_award(jwt_token, server_url, release_version):
    try:
        url = f"{server_url}/ClaimAvatarProficiencyAward"
        fields = {
            1: 101000011,
            2: 1
        }
        proto_bytes = encode_protobuf(fields)
        payload = encrypt_aes(proto_bytes)

        headers = {
            "Accept": "*/*",
            "Authorization": f"Bearer {jwt_token}",
            "Content-Type": "application/x-www-form-urlencoded",
            "ReleaseVersion": str(release_version),
            "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
            "X-GA": "v1 1",
            "X-GA-SV": str(int(time.time())),
            "X-Unity-Version": "2018.4.12f1"
        }

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        timeout = aiohttp.ClientTimeout(total=10)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(url, headers=headers, data=payload, ssl=ssl_context) as response:
                content = await response.read()

                if response.status != 200:
                    return None

                decoded = decode_protobuf(content)
                return decoded

    except asyncio.TimeoutError:
        return None
    except Exception as e:
        return None


async def choose_head_pic(jwt_token, server_url, release_version):
    try:
        url = f"{server_url}/ChooseHeadPic"
        fields = {
            1: 902000119
        }
        proto_bytes = encode_protobuf(fields)
        payload = encrypt_aes(proto_bytes)

        headers = {
            "Accept": "*/*",
            "Authorization": f"Bearer {jwt_token}",
            "Content-Type": "application/x-www-form-urlencoded",
            "ReleaseVersion": str(release_version),
            "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
            "X-GA": "v1 1",
            "X-GA-SV": str(int(time.time())),
            "X-Unity-Version": "2018.4.12f1"
        }

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        timeout = aiohttp.ClientTimeout(total=10)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(url, headers=headers, data=payload, ssl=ssl_context) as response:
                content = await response.read()

                if response.status != 200:
                    return None

                decoded = decode_protobuf(content)
                return decoded

    except asyncio.TimeoutError:
        return None
    except Exception as e:
        return None


async def select_preset_loadout(jwt_token, server_url, release_version):
    try:
        url = f"{server_url}/SelectPresetLoadout"
        fields = {
            "1": {
                "1": 101000037
            },
            "2": {
                "1": 101000037,
                "2": {
                    "0": ""
                },
                "3": {
                    "88": "c6258a20"
                },
                "4": {
                    "0": 0
                }
            },
            "6": {
                "1": {
                    "1": 1,
                    "2": 101000037,
                    "3": {
                        "1": 3,
                        "2": 4106
                    },
                    "6": "PRESET 1"
                }
            },
            "11": 1
        }
        proto_bytes = encode_protobuf(fields)
        payload = encrypt_aes(proto_bytes)

        headers = {
            "Accept": "*/*",
            "Authorization": f"Bearer {jwt_token}",
            "Content-Type": "application/x-www-form-urlencoded",
            "ReleaseVersion": str(release_version),
            "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
            "X-GA": "v1 1",
            "X-GA-SV": str(int(time.time())),
            "X-Unity-Version": "2018.4.12f1"
        }

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        timeout = aiohttp.ClientTimeout(total=10)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(url, headers=headers, data=payload, ssl=ssl_context) as response:
                content = await response.read()

                if response.status != 200:
                    return None
                decoded = decode_protobuf(content)
                return decoded

    except asyncio.TimeoutError:
        return None
    except Exception as e:
        return None


async def request_join_clan(clan_id, jwt_token, server_url, release_version):
    try:
        url = f"{server_url}/RequestJoinClan"
        fields = {"1": int(clan_id), "2": 1}
        proto_bytes = encode_protobuf(fields)
        payload = encrypt_aes(proto_bytes)

        headers = {
            "Accept": "*/*",
            "Authorization": f"Bearer {jwt_token}",
            "Content-Type": "application/x-www-form-urlencoded",
            "ReleaseVersion": str(release_version),
            "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
            "X-GA": "v1 1",
            "X-GA-SV": str(int(time.time())),
            "X-Unity-Version": "2018.4.12f1"
        }

        ssl_context = ssl.create_default_context()
        ssl_context.check_hostname = False
        ssl_context.verify_mode = ssl.CERT_NONE

        timeout = aiohttp.ClientTimeout(total=10)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(url, headers=headers, data=payload, ssl=ssl_context) as response:
                content = await response.read()

                if response.status != 200:
                    return None

                decoded = decode_protobuf(content)
                return decoded

    except asyncio.TimeoutError:
        return None
    except Exception as e:
        return None


async def _auto_play(account_id, region, game_version, key, iv, writers, shared):
    leader_uid = shared["leader_uid"]
    total      = len(shared["all_account_ids"])
    cycle      = 0

    # match found signal event
    shared["match_found_event"] = asyncio.Event()

    # first cycle: account id map populate এবং online writer ready হওয়া পর্যন্ত wait (max 10s)
    for _ in range(20):
        if len(shared["account_id_map"]) >= total and writers.get('online') is not None:
            break
        await asyncio.sleep(0.5)

    while True:
        cycle += 1

        ui_log("READY", f"Round #{cycle}  ·  all {total} accounts online", Fore.GREEN)
        shared["all_joined"].clear()
        shared["match_found_event"].clear()

        # ---- team create ----
        ui_log("TEAM", "Creating BR Rank team...", Fore.MAGENTA)
        await send_packet(create_team_br_rank(region, game_version, key, iv), 'online',
                          chat_writer=writers.get('chat'), online_writer=writers.get('online'))
        await asyncio.sleep(1)
        ui_log("TEAM", "Team created  ✔", Fore.GREEN)

        # ---- invite ----
        others_guest = [u for u in shared["all_account_ids"] if u != leader_uid]
        for n, guest_uid in enumerate(others_guest, 1):
            real_id = shared["account_id_map"].get(guest_uid)
            if not real_id:
                continue
            ui_log("INVITE", f"Inviting {real_id}  ({n}/{len(others_guest)})", Fore.YELLOW)
            await send_packet(invite_player_in_team(real_id, key, iv, region), 'online',
                              chat_writer=writers.get('chat'), online_writer=writers.get('online'))
            await asyncio.sleep(0.3)

        # ---- সবাই join না হলে 5s পর এমনিই start ----
        try:
            await asyncio.wait_for(shared["all_joined"].wait(), timeout=5)
            ui_log("TEAM", f"Team full  {total}/{total}", Fore.GREEN)
        except asyncio.TimeoutError:
            pass

        ui_log("START", "Starting game...", Fore.CYAN)
        await send_packet(start_game(account_id, key, iv), 'online',
                          chat_writer=writers.get('chat'), online_writer=writers.get('online'))

        # cycle_done event এর জন্য wait — tcp_online reconnect হলে set হয়
        ev = shared["cycle_done"].get(account_id)
        if ev is not None:
            ev.clear()
            try:
                await asyncio.wait_for(ev.wait(), timeout=60)
            except asyncio.TimeoutError:
                pass


async def run_account(guest_uid, guest_password,
                      game_version, release_version, login_url,
                      gop_url_1, vercfg_sign, field_106,
                      shared):


    access_token, open_id, platform = await token_grant(
        guest_uid, guest_password, gop_url_1, game_version)
    if not access_token:
        return

    # IND region detect করতে প্রথমে default payload দিয়ে একবার MajorLogin করি
    _device_id = f"Google|{uuid.uuid4()}"
    major_login_payload, login_data_payload = await get_payload(
        access_token, open_id, platform, game_version, field_106, vercfg_sign)

    _first_response = await major_login(major_login_payload, login_url, release_version)
    if not _first_response:
        return

    _detected_region = _first_response.get(2)

    # IND হলে MajorLogin + GetLoginData দুটোতেই IND-specific payload use করি
    if _detected_region == "IND":
        major_login_payload  = encode_login_payload(open_id, access_token, _device_id)
        login_data_payload   = encode_login_payload(open_id, access_token, _device_id)
        major_login_response = await major_login(major_login_payload, login_url, release_version)
        if not major_login_response:
            return
    else:
        major_login_response = _first_response

    account_id     = major_login_response.get(1)
    shared["account_id_map"][guest_uid] = account_id
    shared["account_id_map"][guest_uid] = account_id
    shared["cycle_done"].setdefault(account_id, asyncio.Event())
    region         = major_login_response.get(2)
    jwt_token      = major_login_response.get(8)
    server_url     = major_login_response.get(10)
    stronghold_raw = major_login_response.get(16, "")
    timestamp      = major_login_response.get(21)
    key            = major_login_response.get(22)
    iv             = major_login_response.get(23)

    await change_bio(bio_text, account_id, jwt_token, server_url, release_version)
    await choose_emote(default_emote_id, account_id, jwt_token, server_url, release_version)
    await give_account_newbie_roles(jwt_token, server_url, release_version)
    await claim_avatar_proficiency_award(jwt_token, server_url, release_version)
    await choose_head_pic(jwt_token, server_url, release_version)
    await select_preset_loadout(jwt_token, server_url, release_version)
    await request_join_clan(target_clan_id, jwt_token, server_url, release_version)

    login_data_response = await get_login_data(login_data_payload, jwt_token, server_url, release_version)
    if not login_data_response:
        return

    chat_server   = login_data_response.get(32)
    online_server = login_data_response.get(14)
    nickname      = login_data_response.get(4)

    acc_info = ui_box("● ONLINE", [
        ("UID",        guest_uid,     Fore.YELLOW),
        ("Account ID", account_id,    Fore.GREEN),
        ("Nickname",   nickname,      Fore.MAGENTA),
        ("Region",     region,        Fore.CYAN),
        ("Chat",       chat_server,   Fore.BLUE),
        ("Online",     online_server, Fore.BLUE),
        ("Clan ID",    target_clan_id, Fore.YELLOW),
    ], Fore.GREEN)

    chat_ip,   chat_port   = chat_server.split(":")
    online_ip, online_port = online_server.split(":")

    auth_chat   = bytes.fromhex(build_auth_packet(account_id, jwt_token, timestamp, key, iv, 'chat'))
    auth_online = bytes.fromhex(build_auth_packet(account_id, jwt_token, timestamp, key, iv, 'online'))

    writers     = {'chat': None, 'online': None}
    ready_event = asyncio.Event()

    is_leader = (guest_uid == shared["leader_uid"])

    chat_task = asyncio.create_task(tcp_chat(
        chat_ip, chat_port, auth_chat, key, iv, ready_event,
        account_id, region, game_version, release_version,
        server_url, jwt_token, writers
    ))
    await ready_event.wait()
    online_task = asyncio.create_task(tcp_online(
        online_ip, online_port, auth_online, key, iv,
        account_id, region, game_version, release_version,
        server_url, jwt_token, stronghold_raw, writers, shared, acc_info
    ))

    if is_leader:
        asyncio.create_task(_auto_play(
            account_id, region, game_version, key, iv, writers, shared
        ))

    await asyncio.gather(chat_task, online_task)


# ACCOUNT GENERATOR
GEN_COUNT   = 4
GEN_THREADS = 2
GEN_COOLDOWN = 15
REGISTER_INTERVAL = 3.0
_register_state = {"lock": None, "ts": 0.0, "pause_until": 0.0}

AES_KEY = bytes([89, 103, 38, 116, 99, 37, 68, 69, 117, 104, 54, 37, 90, 99, 94, 56])
AES_IV  = bytes([54, 111, 121, 90, 68, 114, 50, 50, 69, 51, 121, 99, 104, 106, 77, 37])

KEYSTREAM = bytes([0x30, 0x30, 0x30, 0x32, 0x30, 0x31, 0x37, 0x30,
                   0x30, 0x30, 0x30, 0x30, 0x32, 0x30, 0x31, 0x37,
                   0x30, 0x30, 0x30, 0x30, 0x30, 0x32, 0x30, 0x31,
                   0x37, 0x30, 0x30, 0x30, 0x30, 0x30, 0x32, 0x30])

GGRE_RAW = bytes.fromhex(
    "47475245010101006d020000b260ee08e1f86b4c57f9c70f86bba26ed5d1436bcf52e142db3249d905"
    "eded757764991ca31a8373cdd26eab91b80f3f1f6f262f4f10b895d7b6937ddba30a27197453890e9d"
    "a49373f736c679b8254e2f8e1623e91084a5fdd5374fe478ff99e010834553fddeb0bec4018d142e49"
    "df9bb236675b67e852f92a43586f7a7d4d0d7a197a1d4da32714dab4d069ad53214e2c33b3877420a1"
    "2459738c4c619cbd815fa878bbd104776bb3e1ac7818d5397b04a666ac57f682763ff2df31bc2f846"
    "ddc7904f3dce1bda0c4b01f9698e9166f98c84f92640abe3f6317834a42e5c12573b46842c1a6ea8"
    "fe6ca9c006dca48a2087e1f983dfb5692771e4a0b15b337ad669b1d08b40862b176bace5331b49a7"
    "67375b1a8469012aa70a67b55fe71b72478201d0b3ac7269c064c960361e92ee7ba8a42cc6b582bf9b"
    "965fb388fa9172ad44c4b073ac23c02080a6bcd106b691ffdf4c7cf71e42f2063fcf196e9bddc5e85"
    "be1fe5048eb1b31b460efbb46d76195eef9904c4cba326f2e17ff51fec17dd965aa06dadd4ab07d6"
    "966e4a7c38e8afd66dfde56c872bb87516a8f7313c797e4d80e5ad4a5f7afad95c1e0449254adae052"
    "e71a3fb98399f93ab30848e0d23252dd45e6fd41bc5fa7303dfb846a8fd713a0032a0b0ae96dfba1bb"
    "e41d20abd8099e2cb7fccc329d25bd153029139ef05d090a5093ea557693c0a8d491395b8a23ca844b"
    "3887dd5dfc29ac06f4b9be87883a793211b973465e2644c4f5de02b8ab01571401203fc27404238268"
    "58cc6da0194c195d27aac4ec4b9d23d506c1501d06440aca3fc180926d75d4a004d3dff21eb4ea1e8c"
    "86e6c9627248eff953e1d192d5c8efc006a7e512388ef2ebdb72ee3ad42d719f28e8f994e12ebf4c79"
    "f2ffe3abd7408ccd2236a7b89b2606247a732c10c4"
)

HEX_KEY = "2ee44819e9b4598845141067b281621874d0d5d7af9d8f7e00c1e54715b7d1e3"
API_KEY = HEX_KEY.encode()

REGION_LANG = {
    "ME":      "maruf",
    "IND":     "maruf",
    "ID":      "maruf",
    "VN":      "maruf",
    "TH":      "maruf",
    "BD":      "maruf",
    "PK":      "maruf",
    "TW":      "maruf",
    "RU":      "maruf",
    "SAC":     "maruf",
    "BR":      "maruf",
    "NA":      "maruf",
    "SG":      "maruf",
    "US":      "maruf",
    "EUROPE":  "maruf",
}

DEVICE_MODELS = [
    ("SM-E135F",   "samsung SM-E135F",   "Android 14"),
    ("SM-A125F",   "samsung SM-A125F",   "Android 12"),
    ("SM-A225F",   "samsung SM-A225F",   "Android 13"),
    ("SM-G991B",   "samsung SM-G991B",   "Android 13"),
    ("SM-M325F",   "samsung SM-M325F",   "Android 13"),
    ("Redmi Note 10", "Xiaomi Redmi Note 10", "Android 12"),
    ("Redmi Note 11", "Xiaomi Redmi Note 11", "Android 13"),
    ("M2101K7AG",  "Xiaomi M2101K7AG",   "Android 12"),
    ("CPH2219",    "OPPO CPH2219",       "Android 12"),
    ("CPH2365",    "OPPO CPH2365",       "Android 13"),
    ("vivo 1904",  "vivo 1904",          "Android 11"),
    ("V2111",      "vivo V2111",         "Android 12"),
    ("RMX3263",    "realme RMX3263",     "Android 12"),
    ("RMX3511",    "realme RMX3511",     "Android 13"),
    ("moto g(30)", "motorola moto g(30)","Android 12"),
]

DEVICE_CPUS = [
    "ARMv7 VFPv3 NEON VMH",
    "ARMv8-A NEON",
    "ARMv7 VFPv3 NEON",
    "ARMv8.2-A NEON",
]

DEVICE_GPUS = [
    "Adreno (TM) 640", "Adreno (TM) 610", "Adreno (TM) 619",
    "Mali-G52", "Mali-G57", "Mali-G68", "Mali-G77",
    "PowerVR Rogue GE8320",
]

DEVICE_MEMS = ["1993", "2048", "3072", "4096", "6144"]


def generate_device_info():
    """প্রতি account এর জন্য consistent random device info"""
    model, device_name, android = random.choice(DEVICE_MODELS)
    api = random.choice([30, 31, 32, 33, 34])
    build = ''.join(random.choices(string.ascii_uppercase + string.digits, k=6))
    return {
        "model":       model,
        "device_name": device_name,
        "android":     android,
        "api":         api,
        "build":       build,
        "cpu":         random.choice(DEVICE_CPUS),
        "gpu":         random.choice(DEVICE_GPUS),
        "mem":         random.choice(DEVICE_MEMS),
        "mac":         ':'.join(f"{random.randint(0,255):02x}" for _ in range(6)),
        "device_id":   f"02-{uuid.uuid4()}",   # register + grant এ একই
    }

def generate_password(): return f"MARUF_{random.randint(100000, 999999)}"

def generate_name():
    numbers = ''.join(random.choice("¹²³⁴⁵⁶⁷⁸⁹⁰") for _ in range(5))
    return "MARUF," + numbers

def generate_datadome():
    length = random.randint(150, 200)
    chars = string.ascii_letters + string.digits + "~_-.!*'()"
    return ''.join(random.choices(chars, k=length))

def generate_signature(s):
    return hmac.new(API_KEY, s.encode(), hashlib.sha256).hexdigest()

def _vr(n):
    out = b""
    while True:
        b = n & 0x7F; n >>= 7
        if n: b |= 0x80
        out += bytes([b])
        if not n: return out

def _encode_proto_std(fields):
    out = b""
    for f in sorted(fields.keys()):
        v = fields[f]
        if isinstance(v, bool): out += _vr((f<<3)|0) + _vr(int(v))
        elif isinstance(v, int): out += _vr((f<<3)|0) + _vr(v)
        elif isinstance(v, (str, bytes)):
            if isinstance(v, str): v = v.encode()
            out += _vr((f<<3)|2) + _vr(len(v)) + v
    return out

async def register_account(password, gop_url, app_version, client_hint=None):
    device   = generate_device_info()
    datadome = generate_datadome()

    payload = json.dumps(
        {"app_id": 100067, "client_type": 2, "password": password, "source": 2},
        separators=(',', ':')
    )

    sdk_version = random.choice(["4.0.44","4.0.42","4.0.40","4.0.38","4.0.36","4.0.34"])
    build_num   = random.choice(["2019118525","2019118524","2019118523","2019118522",
                                 "2019118521","2019118520","2019118519","2019118518"])
    lang_rand    = random.choice(["en","en","en","in","id","vi","th"])
    country_rand = random.choice(["GB","US","IN","ID","TH","VN","BD","PK"])

    ua = (f"GarenaMSDK/{sdk_version}({device['model']} ;{device['android']};"
          f"{lang_rand};{country_rand};app {app_version} {build_num};)")

    extra_headers = {}
    if random.random() < 0.5: extra_headers["X-Request-Id"] = str(uuid.uuid4())
    if random.random() < 0.4: extra_headers["X-Session-Id"] = uuid.uuid4().hex
    if random.random() < 0.3:
        extra_headers["X-Client-Version"] = f"{random.randint(1,9)}.{random.randint(0,20)}.{random.randint(0,99)}"
    if random.random() < 0.3:
        extra_headers["Accept-Language"] = random.choice([
            "en-US,en;q=0.9","en-GB,en;q=0.8","en;q=0.9",
            "bn-BD,bn;q=0.9,en;q=0.8","id-ID,id;q=0.9,en;q=0.8",
        ])
    if random.random() < 0.25:
        extra_headers["X-Forwarded-For"] = ".".join(str(random.randint(1,254)) for _ in range(4))

    headers = {
        "User-Agent": ua,
        "Cookie": f"datadome={datadome}",
        "Authorization": f"Signature {generate_signature(payload)}",
        "Accept": random.choice(["application/json","application/json, text/plain, */*"]),
        "Content-Type": "application/json; charset=utf-8",
        "X-Device-Model": device["device_name"],
        "X-OS-Version": device["android"],
        "X-Device-Id": device["device_id"],
        "Connection": random.choice(["keep-alive","Keep-Alive"]),
        "Cache-Control": random.choice(["no-cache","no-store","max-age=0"]),
        **extra_headers,
    }

    url = f"{gop_url.rstrip('/')}/api/v2/oauth/guest:register"

    status, text = await _post_random(
        url, headers, payload,
        timeout_total=random.uniform(12.0, 20.0),
        timeout_connect=random.uniform(5.0, 10.0),
        force_client=client_hint,        # ⬅️ এটা যোগ করুন
    )

    if status is None or text is None:
        return None, None, device, datadome

    try:
        d = json.loads(text)
        if d.get("code") == 0:
            return status, d["data"]["uid"], device, datadome
        return status, None, device, datadome
    except Exception as e:
        _reg_err(f"register JSON parse failed: {type(e).__name__}: {e}")
        return status, None, device, datadome

async def grant_token(uid, password, gop_url, app_version, device, datadome):
    """
    register এ ব্যবহৃত একই device info + একই datadome cookie reuse করে token নেয়।
    """
    conn = aiohttp.TCPConnector(resolver=aiohttp.ThreadedResolver())

    payload = json.dumps({
        "client_id":     100067,
        "client_secret": HEX_KEY,
        "client_type":   2,
        "device_id":     device["device_id"],   # ⬅️ register এর same id
        "password":      password,
        "response_type": "token",
        "uid":           int(uid),
    }, separators=(',', ':'))

    ua = (f"GarenaMSDK/4.0.44({device['model']} ;{device['android']};en;GB;"
          f"app {app_version} 2019118525;)")

    headers = {
        "User-Agent":      ua,
        "Cookie":          f"datadome={datadome}",   # ⬅️ register এর same cookie
        "Authorization":   f"Signature {generate_signature(payload)}",
        "Accept":          "application/json",
        "Content-Type":    "application/json; charset=utf-8",
        "X-Device-Model":  device["device_name"],
        "X-OS-Version":    device["android"],
        "X-Device-Id":     device["device_id"],
    }

    try:
        async with aiohttp.ClientSession(connector=conn) as s:
            url = f"{gop_url}/api/v2/oauth/guest/token:grant"
            async with s.post(
                url,
                headers=headers,
                data=payload,
                timeout=aiohttp.ClientTimeout(total=15),
            ) as r:
                try:
                    d = json.loads(await r.text())
                    if d.get("code") == 0:
                        return d["data"]
                except Exception:
                    pass
    except Exception:
        pass
    return None

async def major_register(release_v, access_token, open_id, name, game_version,
                         login_url, lang_code):
    field14 = bytes(ord(c) ^ KEYSTREAM[i % 32] for i, c in enumerate(open_id))
    fields = {
        "1": name, "2": access_token, "3": open_id, "5": 102000007, "6": 4, "7": 1,
        "13": 1, "14": field14, "15": lang_code, "16": 1, "20": game_version,
        "21": 1, "22": GGRE_RAW,
    }
    proto = encode_protobuf({int(k): v for k, v in fields.items()})
    payload = encrypt_aes(proto)
    url = "https://maruf-loginbp-v1.vercel.app/MajorRegister"
    headers = {
        "Accept": "*/*", "Authorization": "Bearer ",
        "Content-Type": "application/x-www-form-urlencoded",
        "ReleaseVersion": f"{release_v}",
        "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
        "X-GA": "v1 1", "X-GA-SV": str(int(time.time())),
        "X-Unity-Version": "2018.4.12f1",
    }
    try:
        conn = aiohttp.TCPConnector(resolver=aiohttp.ThreadedResolver())
        async with aiohttp.ClientSession(connector=conn) as s:
            async with s.post(url, headers=headers, data=payload,
                              timeout=aiohttp.ClientTimeout(total=30)) as r:
                content = await r.read()
                if r.status != 200 or not content: return None
                for off in [0, 64]:
                    if off >= len(content): continue
                    try:
                        d = decode_protobuf(content[off:])
                        if d and 3 in d: return d
                    except: pass
                if len(content) % 16 == 0:
                    try:
                        pt = AES.new(AES_KEY, AES.MODE_CBC, AES_IV).decrypt(content)
                        pl = pt[-1]
                        if 1 <= pl <= 16 and all(b == pl for b in pt[-pl:]):
                            pt = pt[:-pl]
                        d = decode_protobuf(pt)
                        if d and 3 in d: return d
                    except: pass
                return None
    except: return None

async def gen_get_payload(access_token, open_id, platform, version, lang_code='en', region='BD'):
    device_id = f"Google|{uuid.uuid4()}"

    base = {
        "3":   str(datetime.now())[:-7],
        "4":   "free fire",
        "5":   1,
        "7":   str(version),
        "8":   "Android OS 14 / API-34 (UP1A.231005.007/E135FXXSEEZE2)",
        "9":   "Handheld",
        "10":  "Stay Home-Teletalk",
        "11":  "CarrierDataNetwork",
        "12":  1672,
        "13":  750,
        "14":  "338",
        "15":  "ARMv7 VFPv3 NEON | 2002 | 8",
        "16":  3702,
        "17":  "Mali-G52",
        "18":  "OpenGL ES 3.2 v1.r38p1-01bet0-mbs2v41_0.6d20ec041e51b2f2d25dfc265586ebe8",
        "19":  device_id,
        "20":  "103.230.105.1",
        "21":  lang_code,
        "22":  str(open_id),
        "23":  str(platform),
        "24":  "Handheld",
        "25":  "samsung SM-E135F",
        "26":  region,
        "29":  str(access_token),
        "30":  1,
        "41":  "Stay Home-Teletalk",
        "42":  "4G",
        "57":  "7428b253defc164018c604a1ebbfebdf",
        "60":  52037,
        "61":  12263,
        "62":  3723,
        "63":  3,
        "64":  12391,
        "65":  52037,
        "66":  12391,
        "67":  52037,
        "73":  2,
        "74":  "/data/app/~~11cX1I9a2OsbN_4l-XiBnQ==/com.dts.freefireth-kdI9kYLF2ST2SRTJZatjvg==/lib/arm",
        "76":  1,
        "77":  "b8e0cd5e295eee42f5860d3c86e483dd|/data/app/~~11cX1I9a2OsbN_4l-XiBnQ==/com.dts.freefireth-kdI9kYLF2ST2SRTJZatjvg==/base.apk",
        "78":  3,
        "79":  1,
        "81":  "32",
        "83":  "2019121229",
        "85":  3,
        "86":  "OpenGLES2",
        "87":  8191,
        "88":  int(platform),
        "92":  15209,
        "93":  "android",
        "94":  "KqsHTwH/RGDN0MR+yzK71UI7UefpWrsmG5ee3Tj9n/77BoOFLy3WyYYAq6Av9aKZZZ6co5fPLnK3H5kNh6NZWIF1ZR6ECQoFo/zw4raRlEZLQTxu",
        "95":  111207,
        "96":  '{"cur_rate":null,"support_etc2":false}',
        "97":  1,
        "100": str(platform),
        "102": "b'\x11]\x12FW\t\r\x05c'",
        "104": 5218,
        "105": 1,
        "106": "https://dl-bs.ggpolarbear.com/live/ABHotUpdates/|https://core-bs.ggpolarbear.com/live/ABHotUpdates/|ac2c27398b1d5d95a4b6b6e04fa94066",
        "107": "1.7808b26c4b1c200c",
    }

    major = dict(base)
    major["99"] = str(platform)

    if region == "IND":
        login_data = {
            "3":   str(datetime.now())[:-7],
            "4":   "free fire",
            "5":   1,
            "7":   str(version),
            "8":   "Android OS 15 / API-35 (V1TDS35H.83-20-5-14/24971a-330658)",
            "9":   "Handheld",
            "10":  "airtel",
            "11":  "WIFI",
            "12":  2400,
            "13":  1080,
            "14":  "400",
            "15":  "ARM64 FP ASIMD AES | 2200 | 8",
            "16":  7612,
            "17":  "PowerVR B-Series BXM-8-256",
            "18":  "OpenGL ES 3.2 build 1.15@6133110",
            "19":  device_id,
            "20":  "152.59.31.224",
            "21":  lang_code,
            "22":  str(open_id),
            "23":  str(platform),
            "24":  "Handheld",
            "25":  "motorola moto g54 5G",
            "26":  "IND",
            "29":  str(access_token),
            "30":  1,
            "41":  "airtel",
            "42":  "WIFI",
            "57":  "7428b253defc164018c604a1ebbfebdf",
            "60":  114357,
            "61":  19849,
            "62":  639,
            "64":  20374,
            "65":  114357,
            "66":  20374,
            "67":  114357,
            "73":  3,
            "74":  "/data/app/~~Mr6cMT79PYUj97KuJGEBrQ==/com.garena.game.ffi-aofv3G1fCx5GFdDg47Oi8Q==/lib/arm64",
            "76":  3,
            "77":  "dd9d4c174e0472d34b7fd34bd5924bc9|/data/app/~~Mr6cMT79PYUj97KuJGEBrQ==/com.garena.game.ffi-aofv3G1fCx5GFdDg47Oi8Q==/base.apk",
            "78":  3,
            "79":  2,
            "81":  "64",
            "83":  "2019121269",
            "85":  3,
            "86":  "OpenGLES2",
            "87":  3071,
            "88":  int(platform),
            "90":  "Jabalpur",
            "91":  "MP",
            "92":  11422,
            "93":  "android",
            "94":  "KqsHTwQQgziZ3ASdbaca24VYSnL1s1FSwpGOcobnswClOF330XNEm0smFYu9mxXsmAn5qsy+61LhDMGQPqiWErJVyRTho7rxHMyzIRWWecvKC9ik",
            "95":  111207,
            "96":  '{"cur_rate":[60,30,90,120],"support_etc2":false}',
            "99":  "0",
            "100": str(platform),
            "102": {},
            "104": 22481,
            "105": 1,
            "106": "https://dl-tata.freefireind.in/live/ABHotUpdates/|https://core-tata.freefireind.in/live/ABHotUpdates/|ac2c27398b1d5d95a4b6b6e04fa94066",
            "107": "1.1686d744a88f55b9",
        }
    else:
        login_data = dict(base)
        login_data["90"]  = "Dhaka"
        login_data["91"]  = "C"
        login_data["99"]  = "0"
        login_data["103"] = 1

    proto1 = encode_protobuf(major)
    proto2 = encode_protobuf(login_data)

    return encrypt_aes(proto1), encrypt_aes(proto2)
async def gen_major_login(payload, login_url, release_version):
    url = f"{login_url.rstrip('/')}/MajorLogin"
    headers = {
        "Accept": "*/*", "Authorization": "Bearer ",
        "Content-Type": "application/x-www-form-urlencoded",
        "ReleaseVersion": f"{release_version}",
        "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
        "X-GA": "v1 1", "X-GA-SV": str(int(time.time())),
        "X-Unity-Version": "2018.4.12f1",
    }
    try:
        ssl_ctx = ssl.create_default_context()
        ssl_ctx.check_hostname = False
        ssl_ctx.verify_mode = ssl.CERT_NONE
        async with aiohttp.ClientSession() as s:
            async with s.post(url, data=payload, headers=headers, ssl=ssl_ctx,
                              timeout=aiohttp.ClientTimeout(total=15)) as r:
                if r.status != 200: return None
                content = await r.read()
                if len(content) > 64:
                    d = decode_protobuf(content[64:])
                    if d and 8 in d: return d
                d = decode_protobuf(content)
                if d: return d
    except: return None

async def choose_region(region, jwt, login_url, release_version):
    url = f"{login_url.rstrip('/')}/ChooseRegion"
    payload = encrypt_aes(create_proto({1: region.upper()}))
    headers = {
        "Accept-Encoding": "gzip",
        "Authorization": f"Bearer {jwt}",
        "Connection": "Keep-Alive",
        "Content-Type": "application/x-www-form-urlencoded",
        "ReleaseVersion": f"{release_version}",
        "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
        "X-GA": "v1 1", "X-GA-SV": str(int(time.time())),
        "X-Unity-Version": "2018.4.12f1",
    }
    try:
        ssl_ctx = ssl.create_default_context()
        ssl_ctx.check_hostname = False
        ssl_ctx.verify_mode = ssl.CERT_NONE
        async with aiohttp.ClientSession() as s:
            async with s.post(url, data=payload, headers=headers, ssl=ssl_ctx,
                              timeout=aiohttp.ClientTimeout(total=15)) as r:
                return r.status
    except Exception:
        return None

async def gen_get_login_data(payload, jwt, server_url, release_version):
    url = f"{server_url.rstrip('/')}/GetLoginData"
    headers = {
        "Accept": "*/*", "Authorization": f"Bearer {jwt}",
        "Content-Type": "application/x-www-form-urlencoded",
        "ReleaseVersion": f"{release_version}",
        "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
        "X-GA": "v1 1", "X-GA-SV": str(int(time.time())),
        "X-Unity-Version": "2018.4.12f1",
    }
    try:
        ssl_ctx = ssl.create_default_context()
        ssl_ctx.check_hostname = False
        ssl_ctx.verify_mode = ssl.CERT_NONE
        async with aiohttp.ClientSession() as s:
            async with s.post(url, data=payload, headers=headers, ssl=ssl_ctx,
                              timeout=aiohttp.ClientTimeout(total=15)) as r:
                content = await r.read()
                if r.status != 200: return r.status, None
                return r.status, decode_protobuf(content)
    except: return None, None

async def _rate_limit_register():
    st = _register_state
    async with st["lock"]:
        now = time.monotonic()
        wait = max(REGISTER_INTERVAL - (now - st["ts"]), st["pause_until"] - now)
        if wait > 0:
            await asyncio.sleep(wait)
        st["ts"] = time.monotonic()


async def create_one_account(cv, rv, lu, gop, region, region_lang, client_hint=None):
    password = generate_password()
    name = generate_name()

    # ⬇️ batch-এ force client হলে rate-limit skip (2টা একসাথে যাবে)
    if client_hint is None:
        await _rate_limit_register()

    st, uid, device, datadome = await register_account(
        password, gop, cv, client_hint=client_hint
    )
    if not uid: return None, f"register(status={st})"

    tok = await grant_token(uid, password, gop, cv, device, datadome)
    if not tok: return None, f"grant(uid={uid})"

    access_token = tok["access_token"]
    open_id      = tok["open_id"]
    platform     = tok.get("platform", 4)

    mr = await major_register(rv, access_token, open_id, name, cv, lu, region_lang)
    if not mr or 3 not in mr: return None, f"major_reg(uid={uid})"
    account_id = mr[3]

    mlp, ldp = await gen_get_payload(access_token, open_id, platform, cv, region_lang, region)

    ml = await gen_major_login(mlp, lu, rv)
    if not ml or 8 not in ml: return None, f"login#1(uid={uid})"
    jwt_token     = ml[8]
    server_url    = ml.get(10)
    server_region = ml.get(2)

    cr_status = "skipped"
    if not server_url:
        cr_status = await choose_region(region, jwt_token, lu, rv)
        if cr_status != 200: return None, f"choose_region({cr_status}, uid={uid})"
        mlp2, ldp = await gen_get_payload(access_token, open_id, platform, cv, region_lang, region)
        ml2 = await gen_major_login(mlp2, lu, rv)
        if not ml2 or 8 not in ml2: return None, f"login#2(uid={uid})"
        jwt_token     = ml2[8]
        server_url    = ml2.get(10)
        server_region = ml2.get(2)
        if not server_url: return None, f"no_server_url(uid={uid})"

    ld_status, ld = await gen_get_login_data(ldp, jwt_token, server_url, rv)

    return {
        "uid": uid, "password": password, "name": name,
        "account_id": account_id, "region": server_region,
        "nickname": ld.get(4) if ld else None,
    }, None


def save_accounts_json(accounts, path="accounts.json"):
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(accounts, f, indent=2, ensure_ascii=False)
    os.replace(tmp, path)


async def generate_accounts(cv, rv, lu, gop, region="BD", path="accounts.json"):
    region_lang = REGION_LANG[region]
    _register_state["lock"] = asyncio.Lock()
    _register_state["ts"] = 0.0
    _register_state["pause_until"] = 0.0
    lock = asyncio.Lock()
    accounts = []
    counters = {"claimed": 0}
    save_accounts_json(accounts, path)
    ui_log("GEN", f"Generating {GEN_COUNT} accounts  ·  region {region}", Fore.MAGENTA)

    async def gen_worker():
        while True:
            async with lock:
                if counters["claimed"] >= GEN_COUNT:
                    return
                counters["claimed"] += 1
                slot = counters["claimed"]
            while True:
                acc, e = await create_one_account(cv, rv, lu, gop, region, region_lang)
                if acc and e is None:
                    async with lock:
                        accounts.append({
                            "uid": acc["uid"], "password": acc["password"],
                            "name": acc.get("name"), "account_id": acc["account_id"],
                        })
                        save_accounts_json(accounts, path)
                        n = len(accounts)
                    print(ui_box(f"✔ ACCOUNT CREATED  {n}/{GEN_COUNT}", [
                        ("UID",        acc["uid"],            Fore.YELLOW),
                        ("Password",   acc["password"],       Fore.YELLOW),
                        ("Name",       acc.get("name"),       Fore.MAGENTA),
                        ("Account ID", acc["account_id"],     Fore.GREEN),
                        ("Region",     acc.get("region") or region, Fore.CYAN),
                    ], Fore.GREEN), flush=True)
                    break
                ui_log("FAIL", f"#{slot}  {e}  →  retry", Fore.RED, Fore.RED)

    await asyncio.gather(*[asyncio.create_task(gen_worker()) for _ in range(GEN_THREADS)])
    ui_log("GEN", f"{len(accounts)}/{GEN_COUNT} accounts saved  →  {path}", Fore.GREEN, Fore.GREEN)
    return accounts


def select_region_menu():
    os.system("cls" if os.name == "nt" else "clear")
    ui_banner()
    _REGIONS = [
        ("BD",  "Bangladesh"),
        ("IND", "India"),
        ("ME",  "Middle East"),
        ("ID",  "Indonesia"),
        ("VN",  "Vietnam"),
        ("TH",  "Thailand"),
        ("PK",  "Pakistan"),
        ("TW",  "Taiwan"),
        ("RU",  "Russia"),
        ("SAC", "South America"),
        ("BR",  "Brazil"),
        ("NA",  "North America"),
        ("SG",  "Singapore"),
        ("US",  "United States"),
        ("EUROPE", "Europe"),
    ]
    while True:
        print()
        print(f"{B}{Fore.CYAN}╭─ SELECT REGION {'─' * (UI_W - 16)}{RST}")
        for i, (code, name) in enumerate(_REGIONS, 1):
            print(f"{B}{Fore.CYAN}│{RST}  {B}{Fore.GREEN}[{i}]{RST} {B}{Fore.WHITE}{name} {Fore.YELLOW}({code}){RST}")
        exit_n = len(_REGIONS) + 1
        print(f"{B}{Fore.CYAN}│{RST}  {B}{Fore.RED}[{exit_n}]{RST} {B}{Fore.WHITE}Exit{RST}")
        print(f"{B}{Fore.CYAN}╰{'─' * (UI_W - 1)}{RST}")
        c = ui_input("Choose option")
        if c.isdigit():
            idx = int(c)
            if 1 <= idx <= len(_REGIONS):
                return _REGIONS[idx - 1][0]
            if idx == exit_n:
                return None
        print(f"{B}{Fore.RED}  ✖ Invalid option, enter 1–{exit_n}{RST}")


def ask_clan_id():
    print()
    print(f"{B}{Fore.CYAN}╭─ CLAN {'─' * (UI_W - 8)}{RST}")
    print(f"{B}{Fore.CYAN}│{RST}  {B}{Fore.WHITE}Bots will request to join this clan{RST}")
    print(f"{B}{Fore.CYAN}╰{'─' * (UI_W - 1)}{RST}")
    while True:
        v = ui_input("Enter Clan ID")
        if v.isdigit():
            print(f"{B}{Fore.GREEN}  ✔ Clan ID set: {Fore.YELLOW}{v}{RST}\n")
            return int(v)
        print(f"{B}{Fore.RED}  ✖ Clan ID must be numbers only{RST}")


async def main():
    game_version, release_version, login_url, gop_url_1, gop_url_2, vercfg_sign, field_106 = await update()

    if not gop_url_1 or not login_url or not game_version:
        ui_log("START", "version fetch failed  ·  retrying", Fore.RED, Fore.RED)
        await asyncio.sleep(3)
        return
    if not login_url.endswith("/"):
        login_url += "/"

    print(ui_box("VERSION", [
        ("Game",    game_version,    Fore.GREEN),
        ("Release", release_version, Fore.YELLOW),
    ], Fore.CYAN), flush=True)

    if os.environ.get("FF_BOT_GENERATED") != "1":
        await generate_accounts(game_version, release_version, login_url, gop_url_1,
                                os.environ.get("FF_BOT_REGION", "BD"))
        os.environ["FF_BOT_GENERATED"] = "1"

    accounts = load_accounts("accounts.json")
    if not accounts:
        ui_log("START", "no accounts found in accounts.json", Fore.RED, Fore.RED)
        return

    shared = {
        "all_account_ids": [uid for uid, _ in accounts],
        "leader_uid":      accounts[0][0],
        "online_events":   {},
        "all_joined":      asyncio.Event(),
        "account_id_map":  {},
        "cycle_done":      {},
    }

    tasks = [
        asyncio.create_task(run_account(
            uid, pwd,
            game_version, release_version, login_url,
            gop_url_1, vercfg_sign, field_106,
            shared
        ))
        for uid, pwd in accounts
    ]

    await asyncio.gather(*tasks)


async def run():
    try:
        await asyncio.wait_for(main(), timeout=6 * 60 * 60)
    except asyncio.TimeoutError:
        pass
    except asyncio.CancelledError:
        raise
    except Exception as e:
        await asyncio.sleep(3)


if __name__ == '__main__':
    try:
        if os.environ.get("FF_BOT_CLAN") is None:
            _sel = select_region_menu()
            if _sel is None:
                sys.exit(0)
            os.environ["FF_BOT_REGION"] = _sel
            os.environ["FF_BOT_CLAN"] = str(ask_clan_id())
        target_clan_id = int(os.environ["FF_BOT_CLAN"])
        asyncio.run(run())
    except (KeyboardInterrupt, EOFError):
        sys.exit(0)

    # Android embeds Python in the app process; it cannot exec-restart
    # the interpreter. Desktop builds retain the original restart behavior.
    if os.environ.get("FF_BOT_ANDROID_EMBEDDED") != "1":
        os.execv(sys.executable, [sys.executable] + sys.argv)