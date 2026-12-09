/*===================================================================*/
/*  headless.cpp : System layer for upstream InfoNES core             */
/*                                                                   */
/*  PURPOSE                                                          */
/*    Use the *upstream* InfoNES CPU/PPU/APU (K6502.cpp, InfoNES.cpp,  */
/*    InfoNES_pAPU.cpp, mapper/*.cpp) as an INDEPENDENT ORACLE for     */
/*    assets/galaxian_nes.nes, and dump runtime PPU state.            */
/*                                                                   */
/*    Only the system hooks (InfoNES_System.h) are written here:      */
/*    ROM loading, joypad injection, frame counting, memory export.   */
/*    No emulation logic is implemented in this file.                 */
/*                                                                   */
/*  SELF-TEST (external oracle must be proven correct before use)     */
/*    --selftest checks facts already nailed down by                  */
/*    tools/verify_chr_pages.py (21 assertions, in run.sh --test):    */
/*      * CHR file offset = 16 + PRG*16384 = 0x4010                   */
/*      * font tiles 0..42 == ASCII-48, identical in both 4KB pages   */
/*      * tile 43 == single centered 5px bar (row 4)                  */
/*      * BG/SP half pages are NOT mirrors (188/256 differ)           */
/*    plus a live PPU check: after N frames the core must have        */
/*    executed the reset vector and reached VBlank repeatedly.        */
/*===================================================================*/

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdarg.h>

#include "InfoNES.h"
#include "InfoNES_System.h"
#include "InfoNES_pAPU.h"

/*-------------------------------------------------------------------*/
/*  Palette (RGB555, same table as upstream linux/sdl ports)          */
/*-------------------------------------------------------------------*/
WORD NesPalette[ 64 ] =
{
  0x39ce, 0x1071, 0x0015, 0x2013, 0x440e, 0x5402, 0x5000, 0x3c20,
  0x20a0, 0x0100, 0x0140, 0x00e2, 0x0ceb, 0x0000, 0x0000, 0x0000,
  0x5ef7, 0x01dd, 0x10fd, 0x401e, 0x5c17, 0x700b, 0x6ca0, 0x6521,
  0x45c0, 0x0240, 0x02a0, 0x0247, 0x0211, 0x0000, 0x0000, 0x0000,
  0x7fff, 0x1eff, 0x2e5f, 0x223f, 0x79ff, 0x7dd6, 0x7dcc, 0x7e67,
  0x7ae7, 0x4342, 0x2769, 0x2ff3, 0x03bb, 0x0000, 0x0000, 0x0000,
  0x7fff, 0x579f, 0x635f, 0x6b3f, 0x7f1f, 0x7f1b, 0x7ef6, 0x7f75,
  0x7f94, 0x73f4, 0x57d7, 0x5bf9, 0x4ffe, 0x0000, 0x0000, 0x0000
};

/*-------------------------------------------------------------------*/
/*  Host-side state                                                   */
/*-------------------------------------------------------------------*/
static DWORD g_pad1 = 0;
static DWORD g_pad2 = 0;
static long  g_frame = 0;          /* completed frames (LoadFrame calls) */
static long  g_target = 0;         /* stop after this many frames */
static int   g_quit = 0;

/* joypad script: "frame:mask,frame:mask,..."  mask bits: A=1 B=2 Sel=4 Start=8 U=16 D=32 L=64 R=128 */
struct PadEvent { long frame; DWORD mask; };
static PadEvent g_events[ 256 ];
static int      g_nevents = 0;

static const char *g_rompath = NULL;
static const char *g_outprefix = NULL;

/* raw ROM file bytes, kept for selftest cross-check */
static unsigned char *g_file = NULL;
static long g_filelen = 0;

/*-------------------------------------------------------------------*/
/*  Required system hooks                                             */
/*-------------------------------------------------------------------*/
int InfoNES_Menu() { return 0; }

int InfoNES_ReadRom( const char *pszFileName )
{
  FILE *fp = fopen( pszFileName, "rb" );
  if ( !fp ) return -1;

  fseek( fp, 0, SEEK_END );
  g_filelen = ftell( fp );
  fseek( fp, 0, SEEK_SET );
  g_file = (unsigned char *)malloc( g_filelen );
  if ( fread( g_file, 1, g_filelen, fp ) != (size_t)g_filelen ) { fclose(fp); return -1; }
  fclose( fp );

  memcpy( &NesHeader, g_file, sizeof NesHeader );
  if ( memcmp( NesHeader.byID, "NES\x1a", 4 ) != 0 ) return -1;

  memset( SRAM, 0, SRAM_SIZE );

  long off = 16;
  if ( NesHeader.byInfo1 & 4 ) { memcpy( &SRAM[ 0x1000 ], g_file + off, 512 ); off += 512; }

  ROM = (BYTE *)malloc( NesHeader.byRomSize * 0x4000 );
  memcpy( ROM, g_file + off, NesHeader.byRomSize * 0x4000 );
  off += NesHeader.byRomSize * 0x4000;

  if ( NesHeader.byVRomSize > 0 ) {
    VROM = (BYTE *)malloc( NesHeader.byVRomSize * 0x2000 );
    memcpy( VROM, g_file + off, NesHeader.byVRomSize * 0x2000 );
  }
  return 0;
}

void InfoNES_ReleaseRom()
{
  if ( ROM )  { free( ROM );  ROM = NULL; }
  if ( VROM ) { free( VROM ); VROM = NULL; }
}

/* Called by the core at SCAN_UNKNOWN_START (240) of each rendered frame */
void InfoNES_LoadFrame()
{
  g_frame++;
  if ( g_target && g_frame >= g_target ) g_quit = 1;
}

void InfoNES_PadState( DWORD *pdwPad1, DWORD *pdwPad2, DWORD *pdwSystem )
{
  /* apply scheduled events whose frame has been reached */
  for ( int i = 0; i < g_nevents; i++ ) {
    if ( g_events[ i ].frame == g_frame ) g_pad1 = g_events[ i ].mask;
  }
  *pdwPad1 = g_pad1;
  *pdwPad2 = g_pad2;
  *pdwSystem = g_quit ? PAD_SYS_QUIT : 0;
}

void *InfoNES_MemoryCopy( void *d, const void *s, int n ) { return memcpy( d, s, n ); }
void *InfoNES_MemorySet( void *d, int c, int n ) { return memset( d, c, n ); }
void  InfoNES_DebugPrint( char *pszMsg ) { fprintf( stderr, "[core] %s\n", pszMsg ); }
void  InfoNES_Wait() { /* headless: run as fast as possible */ }

void InfoNES_SoundInit( void ) {}
int  InfoNES_SoundOpen( int samples_per_sync, int sample_rate ) { return 0; }
void InfoNES_SoundClose( void ) {}
void InfoNES_SoundOutput( int samples, BYTE *w1, BYTE *w2, BYTE *w3, BYTE *w4, BYTE *w5 ) {}
void InfoNES_MessageBox( char *pszMsg, ... )
{
  va_list ap; va_start( ap, pszMsg );
  vfprintf( stderr, pszMsg, ap );
  va_end( ap );
  fprintf( stderr, "\n" );
}

/*-------------------------------------------------------------------*/
/*  Dump helpers                                                      */
/*-------------------------------------------------------------------*/
static void dump_hexblock( FILE *f, const char *label, const BYTE *p, int len, int perline )
{
  fprintf( f, "%s (%d bytes)\n", label, len );
  for ( int i = 0; i < len; i += perline ) {
    fprintf( f, "  %04X:", i );
    for ( int j = 0; j < perline && i + j < len; j++ ) fprintf( f, " %02X", p[ i + j ] );
    fprintf( f, "\n" );
  }
  fprintf( f, "\n" );
}

static void dump_oam_parsed( FILE *f, const char *label, const BYTE *p )
{
  fprintf( f, "%s : parsed 64 sprites (slot y tile attr x)\n", label );
  for ( int s = 0; s < 64; s++ ) {
    const BYTE *e = p + s * 4;
    fprintf( f, "  slot=%02d y=%02X tile=%02X attr=%02X x=%02X\n",
             s, e[0], e[1], e[2], e[3] );
  }
  fprintf( f, "\n" );
}

static void write_png_gray( const char *path, const WORD *fb, int w, int h )
{
  /* minimal RGB PNG writer (no external deps) */
  int rawlen = h * ( 1 + w * 3 );
  unsigned char *raw = (unsigned char *)malloc( rawlen );
  int k = 0;
  for ( int y = 0; y < h; y++ ) {
    raw[ k++ ] = 0;
    for ( int x = 0; x < w; x++ ) {
      WORD c = fb[ y * w + x ];
      /* RGB555 -> 8bit */
      int r = ( c >> 10 ) & 31, g = ( c >> 5 ) & 31, b = c & 31;
      raw[ k++ ] = (unsigned char)( ( r * 255 ) / 31 );
      raw[ k++ ] = (unsigned char)( ( g * 255 ) / 31 );
      raw[ k++ ] = (unsigned char)( ( b * 255 ) / 31 );
    }
  }
  /* zlib stored (uncompressed) deflate blocks */
  int nblocks = ( rawlen + 65534 ) / 65535;
  int zlen = 2 + rawlen + nblocks * 5 + 4;
  unsigned char *z = (unsigned char *)malloc( zlen );
  int zi = 0;
  z[ zi++ ] = 0x78; z[ zi++ ] = 0x01;
  int pos = 0;
  while ( pos < rawlen ) {
    int n = rawlen - pos; if ( n > 65535 ) n = 65535;
    int last = ( pos + n >= rawlen ) ? 1 : 0;
    z[ zi++ ] = (unsigned char)last;
    z[ zi++ ] = (unsigned char)( n & 0xff );
    z[ zi++ ] = (unsigned char)( ( n >> 8 ) & 0xff );
    z[ zi++ ] = (unsigned char)( ( ~n ) & 0xff );
    z[ zi++ ] = (unsigned char)( ( ( ~n ) >> 8 ) & 0xff );
    memcpy( z + zi, raw + pos, n ); zi += n;
    pos += n;
  }
  unsigned long a = 1, b = 0;
  for ( int i = 0; i < rawlen; i++ ) { a = ( a + raw[i] ) % 65521; b = ( b + a ) % 65521; }
  unsigned long adler = ( b << 16 ) | a;
  z[ zi++ ] = (unsigned char)( adler >> 24 ); z[ zi++ ] = (unsigned char)( adler >> 16 );
  z[ zi++ ] = (unsigned char)( adler >> 8 );  z[ zi++ ] = (unsigned char)( adler );

  FILE *f = fopen( path, "wb" );
  if ( !f ) { free(raw); free(z); return; }
  static const unsigned char sig[8] = {137,80,78,71,13,10,26,10};
  fwrite( sig, 1, 8, f );

  /* crc32 */
  static unsigned long crctab[256]; static int init = 0;
  if ( !init ) {
    for ( unsigned long n = 0; n < 256; n++ ) {
      unsigned long c = n;
      for ( int kk = 0; kk < 8; kk++ ) c = ( c & 1 ) ? ( 0xedb88320UL ^ ( c >> 1 ) ) : ( c >> 1 );
      crctab[ n ] = c;
    }
    init = 1;
  }
  struct Chunk { const char *type; const unsigned char *data; int len; };
  unsigned char ihdr[13];
  ihdr[0]=(w>>24)&255; ihdr[1]=(w>>16)&255; ihdr[2]=(w>>8)&255; ihdr[3]=w&255;
  ihdr[4]=(h>>24)&255; ihdr[5]=(h>>16)&255; ihdr[6]=(h>>8)&255; ihdr[7]=h&255;
  ihdr[8]=8; ihdr[9]=2; ihdr[10]=0; ihdr[11]=0; ihdr[12]=0;
  Chunk chunks[3] = { {"IHDR", ihdr, 13}, {"IDAT", z, zi}, {"IEND", NULL, 0} };
  chunks[0].type = "IHDR";
  for ( int ci = 0; ci < 3; ci++ ) {
    unsigned char lenb[4] = { (unsigned char)(chunks[ci].len>>24), (unsigned char)(chunks[ci].len>>16),
                              (unsigned char)(chunks[ci].len>>8), (unsigned char)chunks[ci].len };
    fwrite( lenb, 1, 4, f );
    unsigned long crc = 0xffffffffUL;
    for ( int i = 0; i < 4; i++ ) crc = crctab[ ( crc ^ (unsigned char)chunks[ci].type[i] ) & 255 ] ^ ( crc >> 8 );
    fwrite( chunks[ci].type, 1, 4, f );
    for ( int i = 0; i < chunks[ci].len; i++ ) crc = crctab[ ( crc ^ chunks[ci].data[i] ) & 255 ] ^ ( crc >> 8 );
    if ( chunks[ci].len ) fwrite( chunks[ci].data, 1, chunks[ci].len, f );
    crc ^= 0xffffffffUL;
    unsigned char crcb[4] = { (unsigned char)(crc>>24), (unsigned char)(crc>>16),
                              (unsigned char)(crc>>8), (unsigned char)crc };
    fwrite( crcb, 1, 4, f );
  }
  fclose( f );
  free( raw ); free( z );
}

static void dump_state( const char *prefix )
{
  char path[ 1024 ];

  snprintf( path, sizeof path, "%s.txt", prefix );
  FILE *f = fopen( path, "w" );
  if ( !f ) { fprintf( stderr, "cannot write %s\n", path ); return; }

  fprintf( f, "# InfoNES (upstream core) runtime dump\n" );
  fprintf( f, "# rom=%s frames=%ld pad1_final=0x%02lX\n", g_rompath, g_frame, (unsigned long)g_pad1 );
  fprintf( f, "# mapper=%d prg_banks=%d chr_banks=%d mirroring=%d\n",
           MapperNo, NesHeader.byRomSize, NesHeader.byVRomSize, ROM_Mirroring );
  fprintf( f, "# PPU_R0=%02X PPU_R1=%02X PPU_R2=%02X scanline=%d\n",
           PPU_R0, PPU_R1, PPU_R2, PPU_Scanline );
  fprintf( f, "# BG_base=%s SP_base=%s SP_height=%d\n",
           ( PPU_R0 & R0_BG_ADDR ) ? "$1000" : "$0000",
           ( PPU_R0 & R0_SP_ADDR ) ? "$1000" : "$0000", PPU_SP_Height );
  fprintf( f, "\n" );

  /* shadow OAM candidates: both source pages documented in docs/06 §8 */
  dump_hexblock( f, "RAM $0000-$00FF (shadow OAM source page A, $4014<=#$00)", RAM + 0x0000, 256, 16 );
  dump_hexblock( f, "RAM $0200-$02FF (shadow OAM source page B, $4014<=#$02)", RAM + 0x0200, 256, 16 );
  dump_hexblock( f, "SPRRAM (live PPU OAM as seen by the core)", SPRRAM, 256, 16 );
  dump_oam_parsed( f, "SPRRAM", SPRRAM );
  dump_oam_parsed( f, "RAM $0200", RAM + 0x0200 );

  /* palette */
  dump_hexblock( f, "PPURAM $3F00-$3F1F (palette)", PPURAM + 0x3F00, 32, 16 );

  /* nametables: PPURAM layout is $2000..$3EFF mapped to 0x0000..0x1EFF? use banks */
  fprintf( f, "NAMETABLE via PPUBANK[NAME_TABLE0..3] (each 1KB)\n" );
  for ( int b = 0; b < 4; b++ ) {
    fprintf( f, "  bank%d ptr_offset=%ld\n", b, (long)( PPUBANK[ NAME_TABLE0 + b ] - PPURAM ) );
  }
  fprintf( f, "\n" );
  dump_hexblock( f, "NAMETABLE0 tiles (1KB)", PPUBANK[ NAME_TABLE0 ], 0x3C0, 32 );
  dump_hexblock( f, "NAMETABLE0 attributes (64B)", PPUBANK[ NAME_TABLE0 ] + 0x3C0, 64, 16 );
  dump_hexblock( f, "NAMETABLE1 tiles (1KB)", PPUBANK[ NAME_TABLE1 ], 0x3C0, 32 );

  /* full WRAM for differential work */
  dump_hexblock( f, "RAM $0000-$07FF (full 2KB WRAM)", RAM, 0x800, 16 );

  fclose( f );

  snprintf( path, sizeof path, "%s.png", prefix );
  write_png_gray( path, WorkFrame, NES_DISP_WIDTH, NES_DISP_HEIGHT );

  fprintf( stderr, "dumped %s.txt / %s.png (frames=%ld)\n", prefix, prefix, g_frame );
}

/*-------------------------------------------------------------------*/
/*  Selftest: prove the oracle against already-established facts       */
/*-------------------------------------------------------------------*/
static int chr_tile_ink( const unsigned char *chr, int tile )
{
  const unsigned char *t = chr + tile * 16;
  int ink = 0;
  for ( int y = 0; y < 8; y++ ) {
    unsigned lo = t[ y ], hi = t[ y + 8 ];
    for ( int x = 0; x < 8; x++ ) {
      int bit = 7 - x;
      int v = ( ( lo >> bit ) & 1 ) | ( ( ( hi >> bit ) & 1 ) << 1 );
      if ( v ) ink++;
    }
  }
  return ink;
}

static int selftest()
{
  int pass = 0, fail = 0;
  const long chroff = 16 + (long)NesHeader.byRomSize * 16384;
  const unsigned char *chr = g_file + chroff;

  /* T1: CHR offset must be 0x4010 for this NROM (1x16K PRG + 1x8K CHR) */
  if ( chroff == 0x4010 && g_filelen == 0x6010 ) { printf("  PASS  T1 CHR offset=0x4010 filelen=0x6010\n"); pass++; }
  else { printf("  FAIL  T1 chroff=0x%lX filelen=0x%lX\n", chroff, g_filelen); fail++; }

  /* T2: font tiles identical across both 4KB half pages (0..42) */
  int same = 0;
  for ( int t = 0; t <= 42; t++ )
    if ( memcmp( chr + t*16, chr + 4096 + t*16, 16 ) == 0 ) same++;
  if ( same == 43 ) { printf("  PASS  T2 font tiles 0-42 identical in both pages 43/43\n"); pass++; }
  else { printf("  FAIL  T2 same=%d/43\n", same); fail++; }

  /* T3: tile 16 ('@' = space) empty */
  if ( chr_tile_ink( chr, 16 ) == 0 ) { printf("  PASS  T3 tile16 ink=0\n"); pass++; }
  else { printf("  FAIL  T3 tile16 ink=%d\n", chr_tile_ink(chr,16)); fail++; }

  /* T4: tile 43 = single row (row 4) with 5 ink pixels */
  {
    const unsigned char *t = chr + 43*16;
    int rows[8], ok = 1, row4 = 0;
    for ( int y = 0; y < 8; y++ ) {
      int n = 0;
      for ( int x = 0; x < 8; x++ ) {
        int bit = 7-x;
        int v = ((t[y]>>bit)&1) | (((t[y+8]>>bit)&1)<<1);
        if (v) n++;
      }
      rows[y] = n;
      if ( y == 4 ) row4 = n;
      if ( y != 4 && n != 0 ) ok = 0;
    }
    if ( ok && row4 == 5 ) { printf("  PASS  T4 tile43 = row4 only, 5px\n"); pass++; }
    else { printf("  FAIL  T4 row4=%d others_nonzero=%d\n", row4, !ok); fail++; }
  }

  /* T5: half pages are NOT mirrors: expect 188/256 differ */
  {
    int diff = 0;
    for ( int t = 0; t < 256; t++ )
      if ( memcmp( chr + t*16, chr + 4096 + t*16, 16 ) != 0 ) diff++;
    if ( diff == 188 ) { printf("  PASS  T5 half pages differ 188/256\n"); pass++; }
    else { printf("  FAIL  T5 differ=%d/256\n", diff); fail++; }
  }

  /* T6: live core must reach VBlank and render frames */
  if ( g_frame >= 10 ) { printf("  PASS  T6 core rendered %ld frames\n", g_frame); pass++; }
  else { printf("  FAIL  T6 frames=%ld\n", g_frame); fail++; }

  /* T7: core must have set up a nametable / palette (PPU writes happened) */
  {
    int nz = 0;
    for ( int i = 0; i < 32; i++ ) if ( PPURAM[ 0x3F00 + i ] ) nz++;
    if ( nz > 0 ) { printf("  PASS  T7 palette written (%d/32 nonzero)\n", nz); pass++; }
    else { printf("  FAIL  T7 palette all zero\n"); fail++; }
  }

  /* T8: mapper 0 (NROM) selected */
  if ( MapperNo == 0 ) { printf("  PASS  T8 mapper=0 NROM\n"); pass++; }
  else { printf("  FAIL  T8 mapper=%d\n", MapperNo); fail++; }

  printf( "SELFTEST PASS %d / FAIL %d\n", pass, fail );
  return fail ? 1 : 0;
}

/*-------------------------------------------------------------------*/
/*  main                                                              */
/*-------------------------------------------------------------------*/
int main( int argc, char **argv )
{
  int do_selftest = 0;
  g_target = 300;

  for ( int i = 1; i < argc; i++ ) {
    if ( strcmp( argv[i], "--selftest" ) == 0 ) { do_selftest = 1; g_target = 60; }
    else if ( strcmp( argv[i], "--frames" ) == 0 && i+1 < argc ) g_target = atol( argv[++i] );
    else if ( strcmp( argv[i], "--out" ) == 0 && i+1 < argc ) g_outprefix = argv[++i];
    else if ( strcmp( argv[i], "--pad" ) == 0 && i+1 < argc ) {
      /* "frame:mask,frame:mask" */
      char *s = argv[++i];
      char *tok = strtok( s, "," );
      while ( tok && g_nevents < 256 ) {
        long fr = 0; DWORD mk = 0;
        if ( sscanf( tok, "%ld:%lx", &fr, (unsigned long*)&mk ) == 2 ) {
          g_events[ g_nevents ].frame = fr;
          g_events[ g_nevents ].mask = mk;
          g_nevents++;
        }
        tok = strtok( NULL, "," );
      }
    }
    else g_rompath = argv[i];
  }

  if ( !g_rompath ) {
    fprintf( stderr, "usage: nesdump <rom.nes> [--frames N] [--pad f:mask,...] [--out PREFIX] [--selftest]\n" );
    return 2;
  }

  InfoNES_Init();
  if ( InfoNES_Load( g_rompath ) != 0 ) {
    fprintf( stderr, "load failed: %s\n", g_rompath );
    return 2;
  }
  InfoNES_Reset();
  InfoNES_Cycle();

  int rc = 0;
  if ( do_selftest ) rc = selftest();
  if ( g_outprefix ) dump_state( g_outprefix );
  if ( !do_selftest && !g_outprefix )
    fprintf( stderr, "frames=%ld mapper=%d PPU_R0=%02X PPU_R1=%02X\n",
             g_frame, MapperNo, PPU_R0, PPU_R1 );

  InfoNES_Fin();
  return rc;
}