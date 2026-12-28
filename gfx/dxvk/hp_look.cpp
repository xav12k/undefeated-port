// The screen stays black on a GPU although the game runs: which step of the picture is the first black one, and are the pictures
// that it reads empty? And the shapes (VB, IB) and numbers (constant buffers) it draws with?
//
// When the finished picture is black (gfx/hp_d3d11.cpp, look_at_picture), the next one is followed: each time the game sets other
// targets, 32 places (a 4x4 block for compressed ones) of what was drawn until now and of the pictures the pixel shader reads are
// copied away, and read a few pictures later. One line a step goes to the log. Only on Mali (W64_LOOK_STEPS=1), four times a start.
#include "hp_look.h"
#include <windows.h>
#include <d3d11_1.h>
#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

extern "C" void w64_log(const char* fmt, ...);
extern "C" volatile int hp_look_on = 0;

namespace {
  enum { W = 8, H = 4, MAX = 700 };
  struct One { int step; char kind; int slot; DXGI_FORMAT fmt; unsigned w, h, mip; ID3D11Texture2D* copy; ID3D11Resource* of; bool bc; const char* why; ID3D11Buffer* buf; };
  std::vector<One> s_all;
  int s_step = 0, s_times = 0;
  bool s_busy = false;
  unsigned long s_read = 0, s_next = 0;

  bool isBc(DXGI_FORMAT f) { return (f >= DXGI_FORMAT_BC1_TYPELESS && f <= DXGI_FORMAT_BC5_SNORM) || (f >= DXGI_FORMAT_BC6H_TYPELESS && f <= DXGI_FORMAT_BC7_UNORM_SRGB); }
  unsigned bytes(DXGI_FORMAT f) {
    if (isBc(f)) return (f >= DXGI_FORMAT_BC1_TYPELESS && f <= DXGI_FORMAT_BC1_UNORM_SRGB) || (f >= DXGI_FORMAT_BC4_TYPELESS && f <= DXGI_FORMAT_BC4_SNORM) ? 8 : 16;
    if (f >= DXGI_FORMAT_R32G32B32A32_TYPELESS && f <= DXGI_FORMAT_R32G32B32A32_SINT) return 16;
    if (f >= DXGI_FORMAT_R32G32B32_TYPELESS && f <= DXGI_FORMAT_R32G32B32_SINT) return 12;
    if (f >= DXGI_FORMAT_R16G16B16A16_TYPELESS && f <= DXGI_FORMAT_X32_TYPELESS_G8X24_UINT) return 8;
    if (f >= DXGI_FORMAT_R10G10B10A2_TYPELESS && f <= DXGI_FORMAT_X24_TYPELESS_G8_UINT) return 4;
    if (f >= DXGI_FORMAT_R8G8_TYPELESS && f <= DXGI_FORMAT_R16_SINT) return 2;
    if (f >= DXGI_FORMAT_R8_TYPELESS && f <= DXGI_FORMAT_A8_UNORM) return 1;
    if (f == DXGI_FORMAT_R9G9B9E5_SHAREDEXP || (f >= DXGI_FORMAT_B8G8R8A8_UNORM && f <= DXGI_FORMAT_B8G8R8X8_UNORM_SRGB)) return 4;
    return 0;
  }

  void take(ID3D11DeviceContext* c, ID3D11View* v, char kind, int slot, unsigned mip, unsigned layer) {
    ID3D11Resource* r = nullptr;
    v->GetResource(&r);
    if (!r) return;
    for (auto& o : s_all) if (kind == 'i' && o.kind == 'i' && o.of == r && o.step == s_step) { r->Release(); return; }
    One o = { s_step, kind, slot, DXGI_FORMAT_UNKNOWN, 0, 0, mip, nullptr, r, false, nullptr, nullptr };
    ID3D11Texture2D* t = nullptr;
    if (s_all.size() >= MAX) { r->Release(); return; }
    if (FAILED(r->QueryInterface(__uuidof(ID3D11Texture2D), reinterpret_cast<void**>(&t)))) { r->Release(); return; }      // (a buffer, a 3D picture)
    D3D11_TEXTURE2D_DESC d;
    t->GetDesc(&d);
    o.fmt = d.Format; o.w = std::max(1u, d.Width >> mip); o.h = std::max(1u, d.Height >> mip); o.bc = isBc(d.Format);
    const bool depth = (d.BindFlags & D3D11_BIND_DEPTH_STENCIL) != 0;
    if (depth || d.SampleDesc.Count != 1 || !bytes(d.Format)) o.why = depth ? "depth" : "not looked at";
    else {
      ID3D11Device* dev = nullptr;
      c->GetDevice(&dev);
      const unsigned b = o.bc ? 4 : 1, bw = (o.w + b - 1) / b, bh = (o.h + b - 1) / b;
      D3D11_TEXTURE2D_DESC s = { W * b, H * b, 1, 1, d.Format, { 1, 0 }, D3D11_USAGE_STAGING, 0, D3D11_CPU_ACCESS_READ, 0 };
      if (FAILED(dev->CreateTexture2D(&s, nullptr, &o.copy))) { o.copy = nullptr; o.why = "no copy"; }
      else for (unsigned i = 0; i < W * H; i++) {
        const unsigned x = bw * (2 * (i % W) + 1) / (2 * W) * b, y = bh * (2 * (i / W) + 1) / (2 * H) * b;
        const D3D11_BOX one = { x, y, 0, std::min(x + b, std::max(o.w, x + 1)), std::min(y + b, std::max(o.h, y + 1)), 1 };
        c->CopySubresourceRegion(o.copy, 0, i % W * b, i / W * b, 0, r, mip + layer * d.MipLevels, &one);
      }
      dev->Release();
    }
    t->Release(); r->Release();
    s_all.push_back(o);
  }

  // the first 256 bytes of a buffer from `at` on
  void takeBuffer(ID3D11DeviceContext* c, ID3D11Buffer* b, char kind, int slot, unsigned at) {
    if (s_all.size() >= MAX) return;
    D3D11_BUFFER_DESC d;
    b->GetDesc(&d);
    One o = { s_step, kind, slot, DXGI_FORMAT_UNKNOWN, d.ByteWidth, unsigned(d.Usage), at, nullptr, nullptr, false, nullptr, nullptr };
    if (at < d.ByteWidth) {
      ID3D11Device* dev = nullptr;
      c->GetDevice(&dev);
      D3D11_BUFFER_DESC s = { 256, D3D11_USAGE_STAGING, 0, D3D11_CPU_ACCESS_READ, 0, 0 };
      if (SUCCEEDED(dev->CreateBuffer(&s, nullptr, &o.buf))) {
        const D3D11_BOX part = { at, 0, 0, std::min(at + 256, d.ByteWidth), 1, 1 };
        c->CopySubresourceRegion(o.buf, 0, 0, 0, 0, b, 0, &part);
        o.h = o.h | (part.right - at) << 8;
      } else o.buf = nullptr;
      dev->Release();
    }
    s_all.push_back(o);
  }

  void tell(ID3D11DeviceContext* c) {
    std::string line;
    int step = -1;
    for (auto& o : s_all) {
      if (o.step != step || line.size() > 700) {
        if (!line.empty()) w64_log("%s", line.c_str());
        step = o.step;
        char b[32]; std::snprintf(b, sizeof b, "[step] %d", step); line = b;
      }
      char b[200];
      if (o.kind != 'o' && o.kind != 'i') {
        static const char* const use[] = { "once", "fixed", "fresh", "staging" };
        unsigned got = o.h >> 8, full = 0;
        D3D11_MAPPED_SUBRESOURCE m;
        if (o.buf && SUCCEEDED(c->Map(o.buf, 0, D3D11_MAP_READ, 0, &m))) {
          for (unsigned i = 0; i < got; i++) full += static_cast<uint8_t*>(m.pData)[i] != 0;
          c->Unmap(o.buf, 0);
        }
        if (o.buf) o.buf->Release();
        std::snprintf(b, sizeof b, " | %s%d %s %u+%u: %u of %u bytes set", o.kind == 'v' ? "VB" : o.kind == 'x' ? "IB" : o.kind == 'p' ? "PC" : "VC", o.slot, use[o.h & 3], o.w, o.mip, full, got);
        line += b;
        continue;
      }
      std::snprintf(b, sizeof b, " | %s%d f%d %ux%u", o.kind == 'o' ? "OUT" : "in", o.slot, int(o.fmt), o.w, o.h); line += b;
      if (o.mip) { std::snprintf(b, sizeof b, "/m%u", o.mip); line += b; }
      if (!o.copy) { line += std::string(" ") + (o.why ? o.why : "?"); continue; }
      D3D11_MAPPED_SUBRESOURCE m;
      if (FAILED(c->Map(o.copy, 0, D3D11_MAP_READ, 0, &m))) { line += " no map"; o.copy->Release(); continue; }
      const unsigned n = bytes(o.fmt);
      unsigned zero = 0, nan = 0, kinds = 0;
      std::vector<std::string> seen;
      std::string mid;
      for (unsigned i = 0; i < W * H; i++) {
        const uint8_t* p = static_cast<uint8_t*>(m.pData) + (i / W) * m.RowPitch + n * (i % W);
        const bool half = o.fmt >= DXGI_FORMAT_R16G16B16A16_TYPELESS && o.fmt <= DXGI_FORMAT_R16G16B16A16_FLOAT;
        const bool rgba8 = (o.fmt >= DXGI_FORMAT_R8G8B8A8_TYPELESS && o.fmt <= DXGI_FORMAT_R8G8B8A8_SINT) || o.fmt >= DXGI_FORMAT_B8G8R8A8_UNORM && !o.bc;
        const unsigned colour = half ? 6 : rgba8 ? 3 : n;      // (the last one is how solid it is)
        bool z = true;
        for (unsigned k = 0; k < colour; k++) z = z && !p[k];
        if ((o.fmt == DXGI_FORMAT_R10G10B10A2_UNORM || o.fmt == DXGI_FORMAT_R10G10B10A2_TYPELESS)) { uint32_t v; std::memcpy(&v, p, 4); z = !(v & 0x3FFFFFFF); }
        zero += z;
        if (half) { uint16_t v[4]; std::memcpy(v, p, 8); nan += (v[0] & 0x7C00) == 0x7C00 || (v[1] & 0x7C00) == 0x7C00 || (v[2] & 0x7C00) == 0x7C00; }
        std::string s(reinterpret_cast<const char*>(p), n);
        if (std::find(seen.begin(), seen.end(), s) == seen.end()) { seen.push_back(s); kinds++; }
        if (i == W * H / 2 + W / 2) for (unsigned k = 0; k < std::min(n, 8u); k++) { char h[4]; std::snprintf(h, sizeof h, "%02x", p[k]); mid += h; }
      }
      c->Unmap(o.copy, 0);
      o.copy->Release();
      std::snprintf(b, sizeof b, " %u/32 empty, %u kinds, mid %s", zero, kinds, mid.c_str()); line += b;
      if (nan) { std::snprintf(b, sizeof b, ", %u NOT A NUMBER", nan); line += b; }
    }
    if (!line.empty()) w64_log("%s", line.c_str());
    s_all.clear();
  }
}

extern "C" void hp_look_step(ID3D11DeviceContext* c) {
  if (!hp_look_on || s_busy) return;
  s_busy = true;
  ID3D11RenderTargetView* rt[8] = {};
  ID3D11ShaderResourceView* in[10] = {};
  c->OMGetRenderTargets(8, rt, nullptr);
  const size_t before = s_all.size();
  for (int i = 0; i < 8; i++) if (rt[i]) {
    D3D11_RENDER_TARGET_VIEW_DESC d;
    rt[i]->GetDesc(&d);
    const bool arr = d.ViewDimension == D3D11_RTV_DIMENSION_TEXTURE2DARRAY;
    if (d.ViewDimension == D3D11_RTV_DIMENSION_TEXTURE2D || arr)
      take(c, rt[i], 'o', i, arr ? d.Texture2DArray.MipSlice : d.Texture2D.MipSlice, arr ? d.Texture2DArray.FirstArraySlice : 0);
    rt[i]->Release();
  }
  if (s_all.size() != before) {
    c->PSGetShaderResources(0, 10, in);
    for (int i = 0; i < 10; i++) if (in[i]) {
      D3D11_SHADER_RESOURCE_VIEW_DESC d;
      in[i]->GetDesc(&d);
      if (d.ViewDimension == D3D11_SRV_DIMENSION_TEXTURE2D) take(c, in[i], 'i', i, d.Texture2D.MostDetailedMip, 0);
      in[i]->Release();
    }
  }
  if (s_all.size() != before) {
    ID3D11Buffer* b[6] = {};
    UINT st[2] = {}, at[2] = {}, first[6] = {}, num[6] = {};
    DXGI_FORMAT f;
    c->IAGetVertexBuffers(0, 2, b, st, at);
    for (int i = 0; i < 2; i++) if (b[i]) { takeBuffer(c, b[i], 'v', i, at[i]); b[i]->Release(); b[i] = nullptr; }
    c->IAGetIndexBuffer(b, &f, at);
    if (b[0]) { takeBuffer(c, b[0], 'x', f == DXGI_FORMAT_R32_UINT ? 32 : 16, at[0]); b[0]->Release(); b[0] = nullptr; }
    ID3D11DeviceContext1* c1 = nullptr;
    if (SUCCEEDED(c->QueryInterface(__uuidof(ID3D11DeviceContext1), reinterpret_cast<void**>(&c1)))) {
      c1->VSGetConstantBuffers1(0, 3, b, first, num);
      for (int i = 0; i < 3; i++) if (b[i]) { takeBuffer(c, b[i], 'c', i, first[i] * 16); b[i]->Release(); b[i] = nullptr; }
      c1->PSGetConstantBuffers1(0, 6, b, first, num);
      for (int i = 0; i < 6; i++) if (b[i]) { takeBuffer(c, b[i], 'p', i, first[i] * 16); b[i]->Release(); b[i] = nullptr; }
      c1->Release();
    }
  }
  s_step++;
  s_busy = false;
}

extern "C" void hp_look_black(ID3D11DeviceContext* c, unsigned long n, int black) {
  static int on = -1;
  if (on < 0) { const char* e = std::getenv("W64_LOOK_STEPS"); on = e && std::atoi(e) != 0; }
  if (!on) return;
  if (hp_look_on) {                                             // the picture that was followed is ready
    hp_look_step(c);
    hp_look_on = 0;
    s_read = n + 5;
    return;
  }
  if (s_read && n >= s_read) {
    s_read = 0;
    w64_log("[step] picture %lu was black: %d steps, 32 places of each target (OUT) and of the pictures it reads (in)", n - 5, s_step);
    s_busy = true; tell(c); s_busy = false;
    return;
  }
  if (black && !s_read && s_times < 4 && n >= s_next) { s_times++; s_next = n + 1000; s_step = 0; hp_look_on = 1; }
}
