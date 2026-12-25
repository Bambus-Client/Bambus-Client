# Fenster mit derselben Klasse wie Minecraft (GLFW30)
import ctypes, sys, time
from ctypes import wintypes as w
u = ctypes.windll.user32
time.sleep(int(sys.argv[1]))
P = ctypes.WINFUNCTYPE(ctypes.c_ssize_t, w.HWND, w.UINT, w.WPARAM, w.LPARAM)
u.DefWindowProcW.argtypes = [w.HWND, w.UINT, w.WPARAM, w.LPARAM]; u.DefWindowProcW.restype = ctypes.c_ssize_t
proc = P(lambda h, m, a, b: u.DefWindowProcW(h, m, a, b))
class K(ctypes.Structure):
    _fields_ = [('style', w.UINT), ('proc', P), ('a', ctypes.c_int), ('b', ctypes.c_int), ('inst', w.HINSTANCE), ('icon', w.HANDLE), ('cur', w.HANDLE), ('bg', w.HANDLE), ('menu', w.LPCWSTR), ('name', w.LPCWSTR)]
k = K(0, proc, 0, 0, None, None, None, None, None, 'GLFW30'); u.RegisterClassW(ctypes.byref(k))
u.CreateWindowExW.restype = w.HWND
print('Fenster', u.CreateWindowExW(0, 'GLFW30', 'Minecraft 1.21.11', 0x10CF0000, 50, 50, 400, 300, None, None, None, None), flush=True)
m = w.MSG(); ende = time.time() + 60
while time.time() < ende:
    while u.PeekMessageW(ctypes.byref(m), None, 0, 0, 1): u.DispatchMessageW(ctypes.byref(m))
    time.sleep(0.05)
