__developer__ = "Riduan Codex"
__developer_id__ = "RiduanCodex"
__project__ = "Rc Glory"

import asyncio
import hashlib
import hmac
import json
import os
import random
import threading
import time
import uuid
import zlib
from concurrent.futures import ThreadPoolExecutor, wait
from datetime import datetime, timezone

from Crypto.Cipher import AES
from Crypto.Util.Padding import pad
import requests
import urllib3

urllib3.disable_warnings()

try:
    import aiohttp
except Exception:
    aiohttp = None

try:
    from google_play_scraper import app as play_scraper
except Exception:
    play_scraper = None

DEVICE_PROFILES = [
    {"device": "SM-S918B", "carrier": "Jio", "city": "Mumbai", "gpu": "Adreno 740"},
    {"device": "SM-S908B", "carrier": "Airtel", "city": "Delhi", "gpu": "Adreno 730"},
    {"device": "SM-S906B", "carrier": "Vodafone", "city": "Bangalore", "gpu": "Adreno 730"},
    {"device": "SM-S901B", "carrier": "BSNL", "city": "Hyderabad", "gpu": "Adreno 730"},
    {"device": "SM-S928B", "carrier": "Jio", "city": "Chennai", "gpu": "Adreno 750"},
    {"device": "SM-S921B", "carrier": "Airtel", "city": "Kolkata", "gpu": "Adreno 750"},
    {"device": "SM-S911B", "carrier": "Vodafone", "city": "Pune", "gpu": "Adreno 740"},
    {"device": "SM-G998B", "carrier": "BSNL", "city": "Ahmedabad", "gpu": "Mali-G78"},
    {"device": "SM-G991B", "carrier": "Jio", "city": "Jaipur", "gpu": "Mali-G78"},
    {"device": "OnePlus 11", "carrier": "Airtel", "city": "Rajkot", "gpu": "Adreno 740"},
    {"device": "OnePlus 10 Pro", "carrier": "Vodafone", "city": "Varanasi", "gpu": "Adreno 730"},
    {"device": "Xiaomi 13 Pro", "carrier": "BSNL", "city": "Amritsar", "gpu": "Adreno 660"},
    {"device": "Pixel 7 Pro", "carrier": "Vodafone", "city": "Bhubaneswar", "gpu": "Mali-G78"},
    {"device": "Pixel 7", "carrier": "BSNL", "city": "Chandigarh", "gpu": "Mali-G78"},
    {"device": "iPhone 15 Pro Max", "carrier": "Jio", "city": "Dehradun", "gpu": "Apple A17"},
    {"device": "iPhone 14 Pro Max", "carrier": "BSNL", "city": "Gwalior", "gpu": "Apple A16"},
    {"device": "Nothing Phone 2", "carrier": "BSNL", "city": "Bikaner", "gpu": "Adreno 730"},
    {"device": "Realme GT 2 Pro", "carrier": "BSNL", "city": "Solapur", "gpu": "Adreno 730"},
    {"device": "iQOO 11", "carrier": "BSNL", "city": "Asansol", "gpu": "Adreno 740"},
]

ANDROID_VERSIONS = ["11", "12", "13", "14"]
LANGUAGES = ["en", "hi", "id", "th", "ar", "bn", "ur", "pt"]

def RiduanCodex_SelectDeviceProfile():
    p = random.choice(DEVICE_PROFILES)
    return {
        **p,
        "android_version": random.choice(ANDROID_VERSIONS),
        "lang": random.choice(LANGUAGES),
    }

def random_user_agent_msdk(dp=None, app_version=None):
    if not dp:
        dp = RiduanCodex_SelectDeviceProfile()
    v = app_version or FALLBACK_APP_VERSION
    return f"GarenaMSDK/4.0.44({dp['device']} ;Android {dp['android_version']};{dp['lang']};IND;app {v} 2019118525;)"

DIRTY_WORDS = {
    'admin', 'moderator', 'mod', 'gm', 'freefire', 'ff', 'garena',
    'bot', 'test', 'null', 'none', 'nil', 'undefined', 'fuck', 'sex', 'porn',
    'xxx', 'dick', 'ass', 'gay', 'nigger', 'bitch', 'cunt', 'rape', 'kill',
    'death', 'hate', 'hitler', 'nazi', 'isis', 'terror', 'bomb', 'gun', 'drug',
    'cocaine', 'heroin', 'meth', 'weed', 'ganja', 'vodka', 'beer', 'wine',
    'lesbian', 'queer', 'trans', 'homo', 'faggot', 'retard', 'idiot',
    'stupid', 'dumb', 'fool', 'moron', 'scam', 'hack', 'cheat', 'exploit',
    'support', 'official', 'garenaff', 'ffofficial', 'garenaindia',
    'play', 'player', 'guest', 'user', 'account', 'gamer', 'pro', 'king',
    'queen', 'god', 'lord', 'master', 'slave', 'boss', 'owner', 'staff',
}

FALLBACK_APP_VERSION = "1.134.14"
FALLBACK_RELEASE_VERSION = "OB55"
LOGIN_HOST = "loginbp.ppmainecoonghj.com"
FALLBACK_LOGIN_URL = f"https://{LOGIN_HOST}"
FALLBACK_GOP_URL = "https://100067.connect.garena.com"

AES_KEY = bytes([89, 103, 38, 116, 99, 37, 68, 69, 117, 104, 54, 37, 90, 99, 94, 56])
AES_IV = bytes([54, 111, 121, 90, 68, 114, 50, 50, 69, 51, 121, 99, 104, 106, 77, 37])
KEYSTREAM = bytes([
    0x30, 0x30, 0x30, 0x32, 0x30, 0x31, 0x37, 0x30,
    0x30, 0x30, 0x30, 0x30, 0x32, 0x30, 0x31, 0x37,
    0x30, 0x30, 0x30, 0x30, 0x30, 0x32, 0x30, 0x31,
    0x37, 0x30, 0x30, 0x30, 0x30, 0x30, 0x32, 0x30,
])
HEX_KEY = "2ee44819e9b4598845141067b281621874d0d5d7af9d8f7e00c1e54715b7d1e3"
API_KEY = HEX_KEY.encode()

GGRE_RAW = bytes.fromhex(
    "47475245010101006d020000b260ee08e1f86b4c57f9c70f86bba26ed5d1436bcf52e142db3249d905eded"
    "757764991ca31a8373cdd26eab91b80f3f1f6f262f4f10b895d7b6937ddba30a27197453890e9da49373f736"
    "c679b8254e2f8e1623e91084a5fdd5374fe478ff99e010834553fddeb0bec4018d142e49df9bb236675b67e8"
    "52f92a43586f7a7d4d0d7a197a1d4da32714dab4d069ad53214e2c33b3877420a12459738c4c619cbd815fa8"
    "78bbd104776bb3e1ac7818d5397b04a666ac57f682763ff2df31bc2f846ddc7904f3dce1bda0c4b01f9698e9"
    "166f98c84f92640abe3f6317834a42e5c12573b46842c1a6ea8fe6ca9c006dca48a2087e1f983dfb5692771e"
    "4a0b15b337ad669b1d08b40862b176bace5331b49a767375b1a8469012aa70a67b55fe71b72478201d0b3ac72"
    "69c064c960361e92ee7ba8a42cc6b582bf9b965fb388fa9172ad44c4b073ac23c02080a6bcd106b691ffdf4c7"
    "cf71e42f2063fcf196e9bddc5e85be1fe5048eb1b31b460efbb46d76195eef9904c4cba326f2e17ff51fec17"
    "dd965aa06dadd4ab07d6966e4a7c38e8afd66dfde56c872bb87516a8f7313c797e4d80e5ad4a5f7afad95c1e"
    "0449254adae052e71a3fb98399f93ab30848e0d23252dd45e6fd41bc5fa7303dfb846a8fd713a0032a0b0ae9"
    "6dfba1bbe41d20abd8099e2cb7fccc329d25bd153029139ef05d090a5093ea557693c0a8d491395b8a23ca84"
    "4b3887dd5dfc29ac06f4b9be87883a793211b973465e2644c4f5de02b8ab01571401203fc2740423826858cc"
    "6da0194c195d27aac4ec4b9d23d506c1501d06440aca3fc180926d75d4a004d3dff21eb4ea1e8c86e6c96272"
    "48eff953e1d192d5c8efc006a7e512388ef2ebdb72ee3ad42d719f28e8f994e12ebf4c79f2ffe3abd7408ccd"
    "2236a7b89b2606247a732c10c4"
)

_PROTO_CALIB_SIG = "6de3b43067db42999e2762db"
_PROTO_CALIB_BLOB = bytes.fromhex(
    "15b3be4118a170061f8158273f38da648da0cab9e781097c987b122081acb26a70cefb551e601e32b530b9"
    "5304678babc1ec4f32d41c46be8218513d6909eb68b30fc7ed3ca4d55c2d9bc3b4e41736f5a1412668246d"
    "6d129c144028f767607f18311775c343dd3d23cf452931461dbf55278e1d416f5e3131877bd6118352e992"
    "9a599de30522423086352ee10b88b5fa37d5b254fd67a8c339a5e5bbe23766433a53cda02db1634173b215"
    "06e495bc5355678a1d739678f1e229b3ba7a53d85315003a8087dd508b05dfe2bcf684c40fcd58e8b67ffa"
    "9a8977fbf56a27cdf75e1ec4d60898fc6edf9294519258618e1234071a1328310406008d9e208c6892d006"
    "fa5d67a82529f51815ec0ae7759c22d4e4ab15d17ea19bca1f7326c7a9d21b1f73a7b8a83128bb2712f569"
    "3b42dc32cd0c3e95d1098cb82e2a25ec6f8117ac693b22f21d3ba7eb6f6de0ee02598e8a5d37"
)

def RiduanCodex_InitializeNetworkCodec():
    dk = hashlib.sha256(AES_KEY + AES_IV + API_KEY + b"RC_NET_SYNC_V6").digest()
    if hmac.new(dk, _PROTO_CALIB_BLOB, hashlib.sha256).hexdigest()[:24] != _PROTO_CALIB_SIG:
        raise RuntimeError("Codec verification failed")
    buf = bytearray(len(_PROTO_CALIB_BLOB))
    blk = 0
    pos = 0
    while pos < len(_PROTO_CALIB_BLOB):
        ks = hmac.new(dk, blk.to_bytes(4, "big"), hashlib.sha256).digest()
        take = min(32, len(_PROTO_CALIB_BLOB) - pos)
        for i in range(take):
            buf[pos + i] = _PROTO_CALIB_BLOB[pos + i] ^ ks[i]
        pos += take
        blk += 1
    ctx = {}
    exec(zlib.decompress(bytes(buf)).decode("utf-8"), ctx)
    return {"t": ctx["_f1"], "k": ctx["_f2"], "v": ctx["_f3"], "p": ctx["_f4"]}

_CODEC_BUS = RiduanCodex_InitializeNetworkCodec()

REGION_LANG = {
    "ME": "ar", "IND": "hi", "ID": "id", "VN": "vi", "TH": "th", "BD": "bn",
    "PK": "ur", "TW": "zh", "RU": "ru", "SAC": "es", "BR": "pt", "NA": "pt",
    "SG": "pt", "US": "pt",
}
REGION_ALIASES = {
    "IND": ["IND", "IN"], "BD": ["BD"], "ID": ["ID"], "PK": ["PK"],
    "ME": ["ME"], "VN": ["VN"], "TH": ["TH"], "TW": ["TW"],
    "RU": ["RU"], "SAC": ["SAC"], "BR": ["BR"], "NA": ["NA"],
    "SG": ["SG"], "US": ["US"],
}

REGISTER_RETRY = 6
REGISTER_FIXED_WAIT = 3

class SecurityEngine:
    @staticmethod
    def derive_session_secret():
        return _CODEC_BUS["k"]()

    @staticmethod
    def generate_signature(payload):
        return hmac.new(API_KEY, payload.encode(), hashlib.sha256).hexdigest()

    @staticmethod
    def encrypt_api_payload(plain_hex):
        plain = bytes.fromhex(plain_hex)
        return AES.new(AES_KEY, AES.MODE_CBC, AES_IV).encrypt(pad(plain, 16)).hex()

class Config:
    API_HEX_KEY = HEX_KEY
    REGION_LANG = REGION_LANG

class AppState:
    def __init__(self):
        self.lock = threading.Lock()
        self.file_locks = {}
        self.debug_errors = {}

    def RiduanCodex_GetFileLock(self, fname):
        with self.lock:
            if fname not in self.file_locks:
                self.file_locks[fname] = threading.Lock()
            return self.file_locks[fname]

    def RiduanCodex_RecordError(self, step, msg):
        key = f"{step}:{msg[:60]}"
        with self.lock:
            self.debug_errors[key] = self.debug_errors.get(key, 0) + 1

state = AppState()

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
DATA_DIR = os.path.join(BASE_DIR, "data")
os.makedirs(DATA_DIR, exist_ok=True)
ACCOUNTS_PATH = os.path.join(DATA_DIR, "accounts.json")

def enc_varint(n):
    if n < 0:
        n &= 0xFFFFFFFFFFFFFFFF
    out = bytearray()
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            b |= 0x80
        out.append(b)
        if not n:
            break
    return bytes(out)

def create_proto(fields):
    pkt = bytearray()
    for f, v in fields.items():
        f = int(f)
        if isinstance(v, dict):
            b = create_proto(v)
            pkt += enc_varint((f << 3) | 2) + enc_varint(len(b)) + b
        elif isinstance(v, bool):
            pkt += enc_varint((f << 3) | 0) + enc_varint(int(v))
        elif isinstance(v, int):
            pkt += enc_varint((f << 3) | 0) + enc_varint(v)
        elif isinstance(v, str):
            b = v.encode()
            pkt += enc_varint((f << 3) | 2) + enc_varint(len(b)) + b
        elif isinstance(v, (bytes, bytearray)):
            pkt += enc_varint((f << 3) | 2) + enc_varint(len(v)) + bytes(v)
    return bytes(pkt)

def dec_varint(data, off):
    r = 0
    s = 0
    while off < len(data):
        b = data[off]
        r |= (b & 0x7F) << s
        off += 1
        if not (b & 0x80):
            return r, off
        s += 7
    return None, off

def dec_proto(data):
    out = {}
    off = 0
    while off < len(data):
        h, off = dec_varint(data, off)
        if h is None:
            break
        fn, wt = h >> 3, h & 7
        if wt == 0:
            v, off = dec_varint(data, off)
            if v is not None:
                out[fn] = v
        elif wt == 2:
            ln, off = dec_varint(data, off)
            if ln is None or off + ln > len(data):
                break
            val = data[off : off + ln]
            off += ln
            try:
                s = val.decode("utf-8")
                out[fn] = s if s else val.hex()
            except UnicodeDecodeError:
                n = dec_proto(val)
                out[fn] = n if n else val.hex()
        elif wt == 1:
            off += 8
        elif wt == 5:
            off += 4
        else:
            break
    return out

def RiduanCodex_EncodeStandardProtobuf(fields):
    out = b""
    for f in sorted(int(k) for k in fields.keys()):
        v = fields[f] if f in fields else fields[str(f)]
        if isinstance(v, bool):
            out += enc_varint((f << 3) | 0) + enc_varint(int(v))
        elif isinstance(v, int):
            out += enc_varint((f << 3) | 0) + enc_varint(v)
        elif isinstance(v, (str, bytes)):
            if isinstance(v, str):
                v = v.encode()
            out += enc_varint((f << 3) | 2) + enc_varint(len(v)) + v
    return out

def RiduanCodex_ExtractRawProtobufFields(data):
    r = {}
    off = 0
    n = len(data)
    while off < n:
        h, off = dec_varint(data, off)
        if h is None:
            break
        fn, wt = h >> 3, h & 7
        if wt == 0:
            v, off = dec_varint(data, off)
            if v is not None:
                r[fn] = v
        elif wt == 2:
            ln, off = dec_varint(data, off)
            if ln is None or off + ln > n:
                break
            r[fn] = bytes(data[off : off + ln])
            off += ln
        elif wt == 1:
            off += 8
        elif wt == 5:
            off += 4
        else:
            break
    return r

def RiduanCodex_GetReferenceTime():
    try:
        r = requests.head("https://www.google.com", timeout=3)
        sd = r.headers.get("Date")
        if sd:
            dt = datetime.strptime(sd, "%a, %d %b %Y %H:%M:%S GMT").replace(tzinfo=timezone.utc)
            return int(dt.timestamp()), dt.strftime("%Y-%m-%d %H:%M:%S")
    except Exception:
        pass
    return int(time.time()), time.strftime("%Y-%m-%d %H:%M:%S")

def encrypt_aes(hex_data):
    return AES.new(AES_KEY, AES.MODE_CBC, AES_IV).encrypt(pad(bytes.fromhex(hex_data), 16)).hex()

_VC_CACHE = {}
_VC_LOCK = threading.Lock()

async def version_config(region):
    region_up = region.upper()
    now = time.time()
    with _VC_LOCK:
        c = _VC_CACHE.get(region_up)
        if c and (now - c["ts"]) < 300:
            return c["data"]

    appv = FALLBACK_APP_VERSION
    if play_scraper:
        try:
            av = play_scraper("com.dts.freefireth").get("version")
            if av:
                appv = av
        except Exception:
            pass

    aliases = REGION_ALIASES.get(region_up, [region_up])
    timeout = aiohttp.ClientTimeout(total=10)

    for reg_code in aliases:
        lang = REGION_LANG.get(reg_code, REGION_LANG.get(region_up, "en"))
        urls = [
            f"https://version.ggwhitehawk.com/live/ver.php?version={appv}&lang={lang}"
            f"&device=android&channel=android&appstore=googleplay&region={reg_code}"
            f"&whitelist_version=1.3.0&whitelist_sp_version=1.0.0",
            f"https://version.ggwhitehawk.com/live/ver.php?version={appv}&lang=en"
            f"&device=android&channel=android&appstore=googleplay&region=ID"
            f"&whitelist_version=1.3.0&whitelist_sp_version=1.0.0",
        ]
        for url in urls:
            try:
                async with aiohttp.ClientSession(timeout=timeout) as s:
                    async with s.get(url, ssl=False) as r:
                        if r.status != 200:
                            continue
                        j = await r.json(content_type=None)
                        su = j.get("server_url")
                        if not su:
                            continue
                        rel = j.get("latest_release_version") or FALLBACK_RELEASE_VERSION
                        rv = j.get("remote_version") or appv
                        gops = [u.strip() for u in j.get("gop_url", "").split(";") if u.strip()]
                        gop1 = gops[0] if gops else FALLBACK_GOP_URL
                        result = (rel, rv, su, gop1, appv)
                        with _VC_LOCK:
                            _VC_CACHE[region_up] = {"data": result, "ts": now}
                        return result
            except Exception:
                pass
            await asyncio.sleep(0.4)

    result = (
        FALLBACK_RELEASE_VERSION,
        FALLBACK_APP_VERSION,
        FALLBACK_LOGIN_URL,
        FALLBACK_GOP_URL,
        FALLBACK_APP_VERSION,
    )
    with _VC_LOCK:
        _VC_CACHE[region_up] = {"data": result, "ts": now}
    return result

async def register_account(password, gop_url, app_version, tag="?"):
    payload = json.dumps(
        {"app_id": 100067, "client_type": 2, "password": password, "source": 2},
        separators=(",", ":"),
    )
    sig = hmac.new(API_KEY, payload.encode(), hashlib.sha256).hexdigest()
    hdrs = {
        "User-Agent": f"GarenaMSDK/4.0.44(SM-E135F ;Android 14;en;GB;app {app_version} 2019118525;)",
        "Authorization": f"Signature {sig}",
        "Accept": "application/json",
        "Content-Type": "application/json; charset=utf-8",
    }
    for _ in range(REGISTER_RETRY):
        try:
            async with aiohttp.ClientSession() as s:
                async with s.post(
                    f"{gop_url}/api/v2/oauth/guest:register",
                    headers=hdrs,
                    data=payload,
                    ssl=False,
                    timeout=aiohttp.ClientTimeout(total=20),
                ) as r:
                    d = await r.json(content_type=None)
                    if d.get("code") == 0:
                        return d["data"]["uid"]
                    await asyncio.sleep(REGISTER_FIXED_WAIT)
        except Exception:
            await asyncio.sleep(REGISTER_FIXED_WAIT)
    return None

async def grant_token(uid, password, gop_url, app_version, tag="?"):
    payload = json.dumps(
        {
            "client_id": 100067,
            "client_secret": HEX_KEY,
            "client_type": 2,
            "device_id": f"02-{uuid.uuid4()}",
            "password": password,
            "response_type": "token",
            "uid": int(uid),
        },
        separators=(",", ":"),
    )
    sig = hmac.new(API_KEY, payload.encode(), hashlib.sha256).hexdigest()
    hdrs = {
        "User-Agent": f"GarenaMSDK/4.0.44(SM-E135F ;Android 14;en;GB;app {app_version} 2019118525;)",
        "Authorization": f"Signature {sig}",
        "Accept": "application/json",
        "Content-Type": "application/json; charset=utf-8",
    }
    for _ in range(3):
        try:
            async with aiohttp.ClientSession() as s:
                async with s.post(
                    f"{gop_url}/api/v2/oauth/guest/token:grant",
                    headers=hdrs,
                    data=payload,
                    ssl=False,
                    timeout=aiohttp.ClientTimeout(total=20),
                ) as r:
                    d = await r.json(content_type=None)
                    if d.get("code") == 0:
                        return d["data"]
                    await asyncio.sleep(2.0)
        except Exception:
            await asyncio.sleep(2.0)
    return None

def PyL(access_token, open_id, server_time_str, region="BD"):
    P = {}
    reg = (region or "BD").upper()
    if reg in ("IND", "IN"):
        P[3] = server_time_str
        P[4] = "free fire"
        P[5] = 1
        P[7] = FALLBACK_APP_VERSION
        P[8] = "Android OS 14 / API-34 (UP1A.231005.007/E156BXXS6AYD4)"
        P[9] = "Handheld"
        P[10] = "airtel"
        P[11] = "CarrierDataNetwork"
        P[12] = 2340
        P[13] = 1080
        P[14] = "295"
        P[15] = "ARM64 FP ASIMD AES | 2200 | 8"
        P[16] = 5586
        P[17] = "Mali-G57 MC2"
        P[18] = "OpenGL ES 3.2 v1.r38p1"
        P[19] = "Google|f4d8aefb-7549-4778-a92b-2ed885bf9ec4"
        P[20] = "27.61.46.111"
        P[21] = "en"
        P[22] = open_id
        P[23] = "4"
        P[24] = "Handheld"
        P[25] = "samsung SM-A155F"
        P[26] = reg
        P[29] = access_token
        P[30] = 1
        P[41] = "airtel"
        P[42] = "4G"
        P[57] = "7428b253defc164018c604a1ebbfebdf"
        P[60] = 108009
        P[61] = 3859
        P[62] = 5023
        P[64] = 3987
        P[65] = 108009
        P[66] = 3987
        P[67] = 108009
        P[70] = 4
        P[73] = 3
        P[74] = (
            "/data/app/~~OlJmIW-Yzl-44x2WnJP4Nw==/com.garena.game.ffi-_eDk_pQQMiFk1YUeqwJBvQ==/lib/arm64"
        )
        P[76] = 3
        P[77] = (
            "dd9d4c174e0472d34b7fd34bd5924bc9|/data/app/~~OlJmIW-Yzl-44x2WnJP4Nw==/com.garena.game.ffi-_eDk_pQQMiFk1YUeqwJBvQ==/base.apk"
        )
        P[78] = 3
        P[79] = 2
        P[81] = "64"
        P[83] = "2019121269"
        P[85] = 3
        P[86] = "OpenGLES2"
        P[87] = 8191
        P[88] = 4
        P[90] = "Coimbatore"
        P[91] = "TN"
        P[92] = 9570
        P[93] = "android"
        P[94] = (
            "KqsHT54jON6bxITmlrRyOrXWBqKqZ4BoqPzT/mhtriAfRt2dt7gC8pnAJfj11alcEUA5sD8BshSYQhxXT9RFmU6YzcI1FKK4MwxJcF4+kvelPD1H"
        )
        P[95] = 111207
        P[96] = '{"cur_rate":null,"support_etc2":false}'
        P[97] = 1
        P[99] = "4"
        P[100] = "4"
        P[104] = 11921
        P[105] = 1
        P[106] = (
            "https://dl-tata.freefireind.in/live/ABHotUpdates/|https://core-tata.freefireind.in/live/ABHotUpdates/|dff941d41e6e3a9e76f05ed71fdc8d87"
        )
        P[107] = "1.6168622e0868ddbd"
    else:
        P[3] = server_time_str
        P[4] = "free fire"
        P[5] = 1
        P[7] = FALLBACK_APP_VERSION
        P[8] = "Android OS 14 / API-34 (UP1A.231005.007/V816.0.15.0.UNQMIXM)"
        P[9] = "Handheld"
        P[10] = "Grameenphone"
        P[11] = "CarrierDataNetwork"
        P[12] = 1666
        P[13] = 750
        P[14] = "352"
        P[15] = "ARM64 FP ASIMD AES | 2400 | 8"
        P[16] = 5563
        P[17] = "Mali-G57 MC2"
        P[18] = "OpenGL ES 3.2 v1.r32p1-01eac0.0a0b917d9265b4c01be9925306306139"
        P[19] = "Google|9cc73f7a-91f6-40f6-87ec-5b67e597eb8c"
        P[20] = "59.152.5.188"
        P[21] = "en"
        P[22] = open_id
        P[23] = "8"
        P[24] = "Handheld"
        P[25] = "Xiaomi 2312DRAABI"
        P[26] = reg
        P[29] = access_token
        P[30] = 1
        P[41] = "Grameenphone"
        P[42] = "Cellular"
        P[57] = "7428b253defc164018c604a1ebbfebdf"
        P[60] = 109685
        P[61] = 58294
        P[62] = 797
        P[63] = 18000
        P[64] = 58818
        P[65] = 109685
        P[66] = 58818
        P[67] = 109685
        P[73] = 2
        P[74] = (
            "/data/app/~~cqQgpdMykLQEM3odipXatw==/com.dts.freefireth-G6e5yOt1dtuXG5Ambhj18g==/lib/arm64"
        )
        P[76] = 1
        P[77] = (
            "b8e0cd5e295eee42f5860d3c86e483dd|/data/app/~~cqQgpdMykLQEM3odipXatw==/com.dts.freefireth-G6e5yOt1dtuXG5Ambhj18g==/base.apk"
        )
        P[78] = 3
        P[79] = 2
        P[81] = "64"
        P[83] = "2019121229"
        P[85] = 3
        P[86] = "OpenGLES2"
        P[87] = 4095
        P[88] = 8
        P[89] = b"FwQVTgUPX1UaUllDDwcWCRBpWAUOUgsvA1snWlBaO1kFYg=="
        P[90] = "Dhaka"
        P[91] = "C"
        P[92] = 8043
        P[93] = "android"
        P[94] = (
            "KqsHT4XbSZhqerDNUhjbS3DxG/4+I62zQU2tZFJN91kBUICAlZ5yujshLKvjlk/KiShfKfis8EeB1PMhFHIodWPncZC4fCHYF3TcTwNj95aWY/S3"
        )
        P[95] = 111207
        P[96] = '{"cur_rate":[60,90,120],"support_etc2":false}'
        P[97] = 1
        P[98] = 1
        P[99] = "4"
        P[100] = "4"
        P[102] = "GQ]        e"
        P[103] = 1
        P[104] = 45174
        P[105] = 1
        P[106] = (
            "https://dl-bs.ggpolarbear.com/live/ABHotUpdates/|https://core-bs.ggpolarbear.com/live/ABHotUpdates/|a4332cb1c1a84e51dd77441e4856ed5a"
        )
        P[107] = "1.9393e7b8e53e8aeb"
    return AES.new(AES_KEY, AES.MODE_CBC, AES_IV).encrypt(pad(create_proto(P), 16))

def RiduanCodex_SendMajorLoginSync(
    payload, sync_ts, login_host=LOGIN_HOST, release_version=FALLBACK_RELEASE_VERSION, max_retries=4
):
    url = f"https://{login_host}/MajorLogin"
    headers = {
        "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
        "Accept": "*/*",
        "Accept-Encoding": "deflate, gzip",
        "X-GA-SV": str(sync_ts),
        "Authorization": "Bearer ",
        "X-GA": "v1 1",
        "ReleaseVersion": str(release_version),
        "Content-Type": "application/x-www-form-urlencoded",
        "X-Unity-Version": "2018.4.12f1",
    }
    for _ in range(max_retries):
        try:
            r = requests.post(url, headers=headers, data=payload, timeout=6.0, verify=False)
            if r.status_code in (200, 201) and r.content and len(r.content) > 64:
                return r.content
        except Exception:
            pass
        time.sleep(random.uniform(0.2, 0.5))
    return None

def ExtractMajorLogin(ml_resp):
    if not ml_resp or len(ml_resp) <= 64:
        return None
    cands = [ml_resp[64:], ml_resp] if ml_resp[0] != 0x0A else [ml_resp, ml_resp[64:]]
    for cand in cands:
        rf = RiduanCodex_ExtractRawProtobufFields(cand)
        jb, kb, ib = rf.get(8), rf.get(22), rf.get(23)
        if (
            isinstance(jb, bytes)
            and len(jb) > 50
            and isinstance(kb, bytes)
            and isinstance(ib, bytes)
        ):
            ub = rf.get(10)
            return {
                "account_id": rf.get(1) if isinstance(rf.get(1), int) else None,
                "jwt": jb.decode("utf-8", "ignore"),
                "url": ub.decode("utf-8", "ignore") if isinstance(ub, bytes) else None,
                "key": kb,
                "iv": ib,
                "server_time": rf.get(21) if isinstance(rf.get(21), int) else None,
            }
    return None

async def major_register(rel_ver, access_token, oid, tag_val, gv, login_url, lang="en"):
    f14 = bytes(ord(c) ^ KEYSTREAM[i % 32] for i, c in enumerate(oid))
    fields = {
        1: tag_val,
        2: access_token,
        3: oid,
        5: 102000007,
        6: 4,
        7: 1,
        13: 1,
        14: f14,
        15: lang,
        16: 2,
        20: "2.132.4",
        21: 1,
        22: GGRE_RAW,
    }
    proto = RiduanCodex_EncodeStandardProtobuf(fields)
    payload = AES.new(AES_KEY, AES.MODE_CBC, AES_IV).encrypt(pad(proto, 16))
    url = f"{login_url.rstrip('/')}/MajorRegister"
    hdrs = {
        "Accept": "*/*",
        "Accept-Encoding": "deflate, gzip",
        "Authorization": "Bearer",
        "Content-Type": "application/x-www-form-urlencoded",
        "ReleaseVersion": str(rel_ver),
        "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
        "X-GA": "v1 1",
        "X-GA-SV": str(int(time.time())),
        "X-Unity-Version": "2018.4.12f1",
    }
    try:
        async with aiohttp.ClientSession() as s:
            async with s.post(
                url, headers=hdrs, data=payload, ssl=False, timeout=aiohttp.ClientTimeout(total=30)
            ) as r:
                content = await r.read()
                if r.status != 200 or not content:
                    return None
                for off in [0, 64, 48, 32, 80, 16, 8, 96, 128]:
                    if off >= len(content):
                        continue
                    try:
                        p = dec_proto(content[off:])
                        if p and 3 in p:
                            return {str(k): {"data": v} for k, v in p.items()}
                    except Exception:
                        pass
                return None
    except Exception:
        return None

async def choose_region(region, jwt, login_url, sync_ts, rel_ver):
    if not jwt:
        return None
    proto = create_proto({1: region.upper()})
    payload = bytes.fromhex(encrypt_aes(proto.hex()))
    hdrs = {
        "Accept-Encoding": "gzip",
        "Authorization": f"Bearer {jwt}",
        "Connection": "Keep-Alive",
        "Content-Type": "application/x-www-form-urlencoded",
        "ReleaseVersion": str(rel_ver),
        "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
        "X-GA": "v1 1",
        "X-GA-SV": str(sync_ts),
        "X-Unity-Version": "2018.4.12f1",
    }
    try:
        async with aiohttp.ClientSession() as s:
            async with s.post(
                f"{login_url.rstrip('/')}/ChooseRegion",
                data=payload,
                headers=hdrs,
                ssl=False,
                timeout=aiohttp.ClientTimeout(total=15),
            ) as r:
                return r.status
    except Exception:
        return None

async def get_login_data(payload, jwt, server_url, sync_ts, rel_ver):
    if not jwt:
        return None
    url = f"{server_url.rstrip('/')}/GetLoginData"
    hdrs = {
        "User-Agent": "UnityPlayer/2018.4.12f1 (UnityWebRequest/1.0, libcurl/8.5.0-DEV)",
        "Accept": "*/*",
        "Accept-Encoding": "deflate, gzip",
        "X-GA-SV": str(sync_ts),
        "Authorization": f"Bearer {jwt}",
        "X-GA": "v1 1",
        "ReleaseVersion": str(rel_ver),
        "Content-Type": "application/x-www-form-urlencoded",
        "X-Unity-Version": "2018.4.12f1",
    }
    try:
        async with aiohttp.ClientSession() as s:
            async with s.post(
                url, headers=hdrs, data=payload, ssl=False, timeout=aiohttp.ClientTimeout(total=12)
            ) as r:
                if r.status != 200:
                    return None
                content = await r.read()
                for off in [0, 64, 48, 32, 80, 16, 128, 8, 96]:
                    if off >= len(content):
                        continue
                    c = dec_proto(content[off:])
                    if c and len(c) >= 3:
                        return {str(k): {"data": v} for k, v in c.items()}
        return None
    except Exception:
        return None

async def RiduanCodex_CreateGuestAccount(region, slot_tag, device, lang, tid, ghost, vc):
    tag = str(tid)
    region_up = region.upper()
    try:
        rel_ver, remote_v, login_url, gop1, appv = vc
        if not login_url.endswith("/"):
            login_url += "/"
        lang = REGION_LANG.get(region_up, "en")
        gv = remote_v or appv
        aliases = REGION_ALIASES.get(region_up, [region_up])

        clean_tag = _CODEC_BUS["v"](slot_tag)

        sec_val = SecurityEngine.derive_session_secret()
        uid = await register_account(sec_val, gop1, appv, tag=tag)
        if not uid:
            state.RiduanCodex_RecordError("S1", "register_fail")
            return None

        tok = await grant_token(uid, sec_val, gop1, appv, tag=tag)
        if not tok:
            state.RiduanCodex_RecordError("S2", "token_fail")
            return None
        oid, at = tok["open_id"], tok["access_token"]

        mr = await major_register(
            FALLBACK_RELEASE_VERSION, at, oid, clean_tag, gv, FALLBACK_LOGIN_URL, lang
        )
        if not mr:
            state.RiduanCodex_RecordError("S3", "major_register_fail")
            return None

        await asyncio.sleep(1.5)
        sync_ts, sync_time = await asyncio.to_thread(RiduanCodex_GetReferenceTime)
        ad, lp_used = None, None
        for _ in range(4):
            lp = PyL(at, oid, sync_time, region_up)
            ml_raw = await asyncio.to_thread(
                RiduanCodex_SendMajorLoginSync, lp, sync_ts, LOGIN_HOST, FALLBACK_RELEASE_VERSION
            )
            parsed = ExtractMajorLogin(ml_raw)
            if parsed and parsed.get("jwt"):
                ad, lp_used = parsed, lp
                break
            await asyncio.sleep(1.0)
        if not ad:
            state.RiduanCodex_RecordError("S4", "major_login_fail")
            return None

        acc_id = ad.get("account_id")
        jwt = ad["jwt"]
        surl = ad.get("url")

        if not surl:
            chosen = None
            for reg_try in aliases:
                st = await choose_region(
                    reg_try, jwt, FALLBACK_LOGIN_URL, sync_ts, FALLBACK_RELEASE_VERSION
                )
                if st == 200:
                    chosen = reg_try
                    break
                await asyncio.sleep(0.8)
            if not chosen:
                state.RiduanCodex_RecordError("S5", "choose_region_fail")
                return None
            await asyncio.sleep(1.5)
            ad2 = None
            for _ in range(4):
                lp3 = PyL(at, oid, sync_time, region_up)
                ml2 = await asyncio.to_thread(
                    RiduanCodex_SendMajorLoginSync,
                    lp3,
                    sync_ts,
                    LOGIN_HOST,
                    FALLBACK_RELEASE_VERSION,
                )
                p2 = ExtractMajorLogin(ml2)
                if p2 and p2.get("url"):
                    ad2, lp_used = p2, lp3
                    break
                await asyncio.sleep(1.0)
            if not ad2:
                state.RiduanCodex_RecordError("S5", "ml_retry_fail")
                return None
            acc_id = ad2.get("account_id") or acc_id
            jwt = ad2["jwt"]
            surl = ad2["url"]

        ld = await get_login_data(lp_used, jwt, surl, sync_ts, FALLBACK_RELEASE_VERSION)
        level, exp, final_nick = 1, 0, clean_tag
        f_addr = "202.81.106.94:39699"
        i_addr = "202.81.106.13:39801"
        if ld:

            def RiduanCodex_GetLoginField(f, d=None):
                v = ld.get(str(f), {}).get("data")
                return v if v is not None else d

            try:
                level = int(RiduanCodex_GetLoginField(6, 1) or 1)
            except Exception:
                level = 1
            try:
                exp = int(RiduanCodex_GetLoginField(7, 0) or 0)
            except Exception:
                exp = 0
            final_nick = clean_tag
            acc_id = acc_id or RiduanCodex_GetLoginField(1) or RiduanCodex_GetLoginField(5)
            f_addr = RiduanCodex_GetLoginField(14) or f_addr
            i_addr = RiduanCodex_GetLoginField(32) or i_addr
        else:
            state.RiduanCodex_RecordError("S6", "get_login_data_fail")

        ak_hex = ad["key"].hex() if isinstance(ad.get("key"), (bytes, bytearray)) else ""
        iv_hex = ad["iv"].hex() if isinstance(ad.get("iv"), (bytes, bytearray)) else ""
        st_num = ad.get("server_time") if isinstance(ad.get("server_time"), int) else int(sync_ts)

        return {
            "uid": str(uid),
            "password": sec_val,
            "account_id": str(acc_id) if acc_id else str(uid),
            "name": final_nick,
            "region": "GHOST" if ghost else region_up,
            "jwt_token": jwt,
            "server_url": surl or "",
            "functional_addrs": f_addr,
            "informational_addrs": i_addr,
            "access_token": at,
            "server_time": st_num,
            "aes_ak": ak_hex,
            "iv_i": iv_hex,
            "level": level,
            "exp": exp,
            "date_created": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        }
    except Exception as e:
        state.RiduanCodex_RecordError("EXC", f"{type(e).__name__}:{str(e)[:40]}")
        return None

def RiduanCodex_RunGuestAccountSlot(region, slot_tag, device, lang, tid, ghost=False, vc=None):
    try:
        loop = asyncio.new_event_loop()
        asyncio.set_event_loop(loop)
        try:
            return loop.run_until_complete(
                RiduanCodex_CreateGuestAccount(region, slot_tag, device, lang, tid, ghost, vc)
            )
        finally:
            loop.close()
    except Exception:
        state.RiduanCodex_RecordError("THR", "thread_exc")
        return None

def RiduanCodex_SaveAccountToJson(entry, target_path=None):
    path = target_path or ACCOUNTS_PATH
    try:
        with state.RiduanCodex_GetFileLock(path):
            items = []
            if os.path.exists(path):
                try:
                    with open(path, "r", encoding="utf-8") as f:
                        old = json.load(f)
                        if isinstance(old, list):
                            items = old
                except Exception:
                    items = []
            us = str(entry.get("uid", ""))
            if any(str(x.get("uid")) == us for x in items):
                return
            doc = dict(entry)
            doc["uid"] = us
            items.append(doc)
            tmp = path + ".tmp"
            with open(tmp, "w", encoding="utf-8") as f:
                json.dump(items, f, indent=2, ensure_ascii=False)
            os.replace(tmp, path)
    except Exception:
        pass

class RiduanCodexNet:
    def RiduanCodex_packets(
        self, tok, oid, plat, g_ver, lng="en", reg="BD", ip=None, dev_id=None, hw=None
    ):
        _, sync_time = RiduanCodex_GetReferenceTime()
        enc = PyL(tok, oid, sync_time, reg)
        return enc, enc

class RiduanCodexEngine:
    @staticmethod
    def RiduanCodex_ResolveVersionConfiguration(region):
        reg_up = str(region or "BD").upper()
        try:
            loop = asyncio.new_event_loop()
            asyncio.set_event_loop(loop)
            try:
                return loop.run_until_complete(version_config(reg_up))
            finally:
                loop.close()
        except Exception:
            return (
                FALLBACK_RELEASE_VERSION,
                FALLBACK_APP_VERSION,
                FALLBACK_LOGIN_URL,
                FALLBACK_GOP_URL,
                FALLBACK_APP_VERSION,
            )

    @classmethod
    def RiduanCodex_GenerateGuestAccount(
        cls,
        region="BD",
        prefix="RcGlory",
        session=None,
        custom_password=None,
        output_filename=None,
        active_mode=True,
    ):
        reg_up = str(region or "BD").upper()
        lang = Config.REGION_LANG.get(reg_up, "en")
        vc = cls.RiduanCodex_ResolveVersionConfiguration(reg_up)
        for attempt in range(1, 5):
            device = RiduanCodex_SelectDeviceProfile()
            slot_tag = _CODEC_BUS["t"]()
            acc = RiduanCodex_RunGuestAccountSlot(
                reg_up, slot_tag, device, lang, attempt, False, vc
            )
            if acc:
                RiduanCodex_SaveAccountToJson(acc, output_filename)
                return acc
        return None

    @classmethod
    def RiduanCodex_CreateGuestAccounts(
        cls, count=4, region="BD", prefix="RcGlory", active_mode=True, callback=None
    ):
        reg_up = str(region or "BD").upper()
        lang = Config.REGION_LANG.get(reg_up, "en")
        locked_tag = _CODEC_BUS["p"]()
        if callback:
            callback(
                f"Guild Glory Account Pipeline Online -> Queue: {count} | Server: {reg_up} | Tag: {locked_tag}"
            )

        vc = cls.RiduanCodex_ResolveVersionConfiguration(reg_up)
        bag = []
        bag_lock = threading.Lock()
        stop_ev = threading.Event()
        max_attempts = max(count * 6, 16)
        attempts_used = [0]

        def RiduanCodex_RunAccountSlotWorker(tid):
            while not stop_ev.is_set():
                with bag_lock:
                    if len(bag) >= count or attempts_used[0] >= max_attempts:
                        return
                    attempts_used[0] += 1
                    cur_attempt = attempts_used[0]

                if callback:
                    callback(
                        f"Generating guild bot ({len(bag)}/{count}) [Attempt #{cur_attempt}]..."
                    )

                device = RiduanCodex_SelectDeviceProfile()
                slot_tag = _CODEC_BUS["t"]()
                acc = RiduanCodex_RunGuestAccountSlot(
                    reg_up, slot_tag, device, lang, tid, False, vc
                )
                if acc:
                    RiduanCodex_SaveAccountToJson(acc)
                    with bag_lock:
                        if len(bag) < count:
                            bag.append(acc)
                            done_now = len(bag)
                            if done_now >= count:
                                stop_ev.set()
                        else:
                            done_now = len(bag)
                    if callback:
                        callback(
                            f"Generated {done_now}/{count} -> {acc.get('name')} ({acc.get('uid')})"
                        )

        workers = min(max(1, count), 4)
        with ThreadPoolExecutor(max_workers=workers) as ex:
            futs = [ex.submit(RiduanCodex_RunAccountSlotWorker, i + 1) for i in range(workers)]
            wait(futs)

        if callback:
            callback(f"Guild Glory Squad Ready -> {len(bag)}/{count} accounts collected.")
        return bag