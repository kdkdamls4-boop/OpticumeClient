package dev.opticumeclient.client.services.media;

import net.minecraft.util.Mth;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lightweight long-lived Windows WASAPI Loopback audio spectrum worker.
 * Captures system render output via inline C# COM interop (zero external DLLs),
 * runs a 4-band Goertzel analyzer (85 / 320 / 1200 / 4200 Hz) with AGC envelope,
 * and falls back cleanly to {@code IAudioMeterInformation::GetPeakValue()} if needed.
 * Auto-pauses after 15 seconds of inactivity, mirroring {@link SmtcBridge}.
 */
public final class AudioSpectrumBridge {
    private static final AudioSpectrumBridge INSTANCE = new AudioSpectrumBridge();
    private static final long IDLE_STOP_MS = 15_000L;
    private static final long STALE_RESTART_MS = 7_000L;
    private static final long AUDIO_FRESH_MS = 1_500L;
    private static final long ALIVE_FRESH_MS = 2_000L;
    private static final float[] GOERTZEL_FREQS = {85.0f, 320.0f, 1200.0f, 4200.0f};

    private static final String PS_SCRIPT = """
            $ErrorActionPreference = 'SilentlyContinue'
            [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
            [Console]::InputEncoding = [System.Text.Encoding]::UTF8

            $csCode = @'
            using System;
            using System.Runtime.InteropServices;

            public static class OpticumeAudioLoopback {
                private const int CLSCTX_ALL = 23;
                private const int eRender = 0;
                private const int eConsole = 0;
                private const int AUDCLNT_SHAREMODE_SHARED = 0;
                private const uint AUDCLNT_STREAMFLAGS_LOOPBACK = 0x00020000;
                private const int RING_SIZE = 1024;
                private static readonly float[] FREQS = { 85f, 320f, 1200f, 4200f };
                private static readonly float[] BAND_GAINS = { 1.15f, 1.05f, 1.15f, 1.30f };
                private static readonly byte[] _f4 = new byte[4];

                [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
                private class MMDeviceEnumerator {}

                [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                private interface IMMDeviceEnumerator {
                    [PreserveSig] int EnumAudioEndpoints(int dataFlow, int dwStateMask, out IntPtr ppDevices);
                    [PreserveSig] int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice ppEndpoint);
                }

                [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                private interface IMMDevice {
                    [PreserveSig] int Activate(ref Guid iid, int dwClsCtx, IntPtr pActivationParams, [MarshalAs(UnmanagedType.IUnknown)] out object ppInterface);
                }

                [ComImport, Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                private interface IAudioClient {
                    [PreserveSig] int Initialize(int shareMode, uint streamFlags, long hnsBufferDuration, long hnsPeriodicity, IntPtr pFormat, IntPtr audioSessionGuid);
                    [PreserveSig] int GetBufferSize(out uint pNumBufferFrames);
                    [PreserveSig] int GetStreamLatency(out long phnsLatency);
                    [PreserveSig] int GetCurrentPadding(out uint pNumPaddingFrames);
                    [PreserveSig] int IsFormatSupported(int shareMode, IntPtr pFormat, out IntPtr ppClosestMatch);
                    [PreserveSig] int GetMixFormat(out IntPtr ppDeviceFormat);
                    [PreserveSig] int GetDevicePeriod(out long phnsDefaultDevicePeriod, out long phnsMinimumDevicePeriod);
                    [PreserveSig] int Start();
                    [PreserveSig] int Stop();
                    [PreserveSig] int Reset();
                    [PreserveSig] int SetEventHandle(IntPtr eventHandle);
                    [PreserveSig] int GetService(ref Guid riid, [MarshalAs(UnmanagedType.IUnknown)] out object ppv);
                }

                [ComImport, Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                private interface IAudioCaptureClient {
                    [PreserveSig] int GetBuffer(out IntPtr ppData, out uint pNumFramesToRead, out uint pdwFlags, out ulong pu64DevicePosition, out ulong pu64QPCPosition);
                    [PreserveSig] int ReleaseBuffer(uint numFramesRead);
                    [PreserveSig] int GetNextPacketSize(out uint pNumFramesInNextPacket);
                }

                [ComImport, Guid("C02216F6-8C67-4B5B-9D00-D008E73E0064"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                private interface IAudioMeterInformation {
                    [PreserveSig] int GetPeakValue(out float pfPeak);
                }

                private static readonly Guid KSDATAFORMAT_SUBTYPE_IEEE_FLOAT = new Guid("00000003-0000-0010-8000-00aa00389b71");
                private static readonly Guid KSDATAFORMAT_SUBTYPE_PCM = new Guid("00000001-0000-0010-8000-00aa00389b71");
                private static IAudioClient _audioClient;
                private static IAudioCaptureClient _captureClient;
                private static IAudioMeterInformation _meterInfo;
                private static int _channels = 2;
                private static int _sampleRate = 48000;
                private static int _bitsPerSample = 32;
                private static int _formatTag = 3;
                private static bool _isFloat32 = true;
                private static bool _isPcm16 = false;
                private static bool _loopbackOk = false;
                private static bool _meterOk = false;
                private static readonly float[] _ring = new float[RING_SIZE];
                private static int _ringIdx = 0;
                private static readonly float[] _smooth = new float[4];
                private static readonly float[] _agc = { 0.08f, 0.07f, 0.06f, 0.04f };

                private static void SafeRelease(object comObj) {
                    if (comObj != null) {
                        try { Marshal.ReleaseComObject(comObj); } catch {}
                    }
                }

                public static bool Init() {
                    Dispose();
                    IMMDeviceEnumerator enumerator = null;
                    IMMDevice device = null;
                    try {
                        enumerator = (IMMDeviceEnumerator)(new MMDeviceEnumerator());
                        if (enumerator.GetDefaultAudioEndpoint(eRender, eConsole, out device) != 0 || device == null) {
                            return false;
                        }
                        try {
                            Guid iidMeter = new Guid("C02216F6-8C67-4B5B-9D00-D008E73E0064");
                            object meterObj;
                            if (device.Activate(ref iidMeter, CLSCTX_ALL, IntPtr.Zero, out meterObj) == 0 && meterObj != null) {
                                _meterInfo = (IAudioMeterInformation)meterObj;
                                _meterOk = true;
                            }
                        } catch {}

                        try {
                            Guid iidClient = new Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2");
                            object clientObj;
                            if (device.Activate(ref iidClient, CLSCTX_ALL, IntPtr.Zero, out clientObj) == 0 && clientObj != null) {
                                _audioClient = (IAudioClient)clientObj;
                                IntPtr pFmt = IntPtr.Zero;
                                if (_audioClient.GetMixFormat(out pFmt) == 0 && pFmt != IntPtr.Zero) {
                                    int hr;
                                    try {
                                        _formatTag = Marshal.ReadInt16(pFmt, 0) & 0xFFFF;
                                        _channels = Math.Max(1, (int)Marshal.ReadInt16(pFmt, 2));
                                        _sampleRate = Math.Max(8000, Marshal.ReadInt32(pFmt, 4));
                                        _bitsPerSample = (int)Marshal.ReadInt16(pFmt, 14);
                                        _isFloat32 = (_formatTag == 3 && _bitsPerSample == 32);
                                        _isPcm16 = (_formatTag == 1 && _bitsPerSample == 16);
                                        if (_formatTag == 0xFFFE) {
                                            int cbSize = Marshal.ReadInt16(pFmt, 16) & 0xFFFF;
                                            if (cbSize >= 22) {
                                                byte[] guidBytes = new byte[16];
                                                Marshal.Copy(IntPtr.Add(pFmt, 24), guidBytes, 0, 16);
                                                Guid subFormat = new Guid(guidBytes);
                                                if (subFormat == KSDATAFORMAT_SUBTYPE_IEEE_FLOAT && _bitsPerSample == 32) {
                                                    _isFloat32 = true;
                                                } else if (subFormat == KSDATAFORMAT_SUBTYPE_PCM && _bitsPerSample == 16) {
                                                    _isPcm16 = true;
                                                }
                                            }
                                        }
                                        hr = _audioClient.Initialize(AUDCLNT_SHAREMODE_SHARED, AUDCLNT_STREAMFLAGS_LOOPBACK, 500000L, 0L, pFmt, IntPtr.Zero);
                                    } finally {
                                        Marshal.FreeCoTaskMem(pFmt);
                                    }
                                    if (hr == 0) {
                                        Guid iidCap = new Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317");
                                        object capObj;
                                        if (_audioClient.GetService(ref iidCap, out capObj) == 0 && capObj != null) {
                                            _captureClient = (IAudioCaptureClient)capObj;
                                            if (_audioClient.Start() == 0) {
                                                _loopbackOk = true;
                                            }
                                        }
                                    }
                                }
                            }
                        } catch {}
                        if (!_loopbackOk) {
                            SafeRelease(_captureClient);
                            _captureClient = null;
                            SafeRelease(_audioClient);
                            _audioClient = null;
                        }
                        return _loopbackOk || _meterOk;
                    } catch {
                        return false;
                    } finally {
                        SafeRelease(device);
                        SafeRelease(enumerator);
                    }
                }

                public static float[] Sample() {
                    bool gotLoopback = false;
                    if (_loopbackOk && _captureClient != null) {
                        try {
                            uint packetSize;
                            while (_captureClient.GetNextPacketSize(out packetSize) == 0 && packetSize > 0) {
                                IntPtr pData;
                                uint frames, flags;
                                ulong devPos, qpcPos;
                                if (_captureClient.GetBuffer(out pData, out frames, out flags, out devPos, out qpcPos) != 0) break;
                                try {
                                    bool silent = (flags & 2u) != 0u || pData == IntPtr.Zero;
                                    int frameBytes = _channels * Math.Max(1, _bitsPerSample / 8);
                                    for (uint f = 0; f < frames; f++) {
                                        float mono = 0f;
                                        if (!silent) {
                                            int baseOff = (int)(f * frameBytes);
                                            if (_isFloat32) {
                                                for (int ch = 0; ch < _channels; ch++) {
                                                    Marshal.Copy(IntPtr.Add(pData, baseOff + ch * 4), _f4, 0, 4);
                                                    mono += BitConverter.ToSingle(_f4, 0);
                                                }
                                                mono /= _channels;
                                            } else if (_isPcm16) {
                                                for (int ch = 0; ch < _channels; ch++) {
                                                    mono += Marshal.ReadInt16(pData, baseOff + ch * 2) / 32768f;
                                                }
                                                mono /= _channels;
                                            }
                                        }
                                        _ring[_ringIdx] = mono;
                                        _ringIdx = (_ringIdx + 1) % RING_SIZE;
                                    }
                                    gotLoopback = true;
                                } finally {
                                    _captureClient.ReleaseBuffer(frames);
                                }
                            }
                            if (gotLoopback || _loopbackOk) {
                                ComputeGoertzel();
                                return _smooth;
                            }
                        } catch (Exception ex) {
                            _loopbackOk = false;
                            Console.Error.WriteLine("WASAPI loopback error: " + ex.Message);
                            SafeRelease(_captureClient);
                            SafeRelease(_audioClient);
                            _captureClient = null;
                            _audioClient = null;
                        }
                    }

                    if (_meterOk && _meterInfo != null) {
                        try {
                            float peak = 0f;
                            if (_meterInfo.GetPeakValue(out peak) == 0) {
                                if (peak < 0f) peak = 0f;
                                if (peak > 1f) peak = 1f;
                                float[] weights = { 1.0f, 0.85f, 0.65f, 0.45f };
                                for (int i = 0; i < 4; i++) {
                                    float target = Math.Min(1f, peak * weights[i]);
                                    float k = target > _smooth[i] ? 0.55f : 0.18f;
                                    _smooth[i] += (target - _smooth[i]) * k;
                                }
                                return _smooth;
                            }
                        } catch (Exception ex) {
                            _meterOk = false;
                            Console.Error.WriteLine("WASAPI meter error: " + ex.Message);
                            SafeRelease(_meterInfo);
                            _meterInfo = null;
                        }
                    }

                    for (int i = 0; i < 4; i++) _smooth[i] *= 0.82f;
                    return _smooth;
                }

                private static void ComputeGoertzel() {
                    for (int b = 0; b < 4; b++) {
                        float omega = (float)(2.0 * Math.PI * FREQS[b] / _sampleRate);
                        float coeff = 2f * (float)Math.Cos(omega);
                        float s1 = 0f, s2 = 0f;
                        for (int n = 0; n < RING_SIZE; n++) {
                            float x = _ring[(_ringIdx + n) % RING_SIZE];
                            float s0 = x + coeff * s1 - s2;
                            s2 = s1;
                            s1 = s0;
                        }
                        float power = s1 * s1 + s2 * s2 - coeff * s1 * s2;
                        float mag = power > 0f ? (float)Math.Sqrt(power) / (RING_SIZE * 0.5f) : 0f;
                        if (mag > _agc[b]) {
                            _agc[b] = _agc[b] * 0.55f + mag * 0.45f;
                        } else {
                            _agc[b] = Math.Max(0.008f, _agc[b] * 0.985f);
                        }
                        float norm = mag < 0.0012f ? 0f : Math.Min(1f, Math.Max(0f, mag / _agc[b]));
                        if (norm > 0f) {
                            norm = Math.Min(1f, (float)Math.Pow(norm, 0.72) * BAND_GAINS[b]);
                        }
                        float rate = norm > _smooth[b] ? 0.72f : 0.24f;
                        _smooth[b] += (norm - _smooth[b]) * rate;
                    }
                }

                public static bool IsHealthy() {
                    return _loopbackOk || _meterOk;
                }

                public static void Dispose() {
                    _loopbackOk = false;
                    _meterOk = false;
                    try { if (_audioClient != null) _audioClient.Stop(); } catch {}
                    SafeRelease(_captureClient);
                    SafeRelease(_audioClient);
                    SafeRelease(_meterInfo);
                    _captureClient = null;
                    _audioClient = null;
                    _meterInfo = null;
                }
            }
            '@

            try {
                Add-Type -TypeDefinition $csCode -Language CSharp -ErrorAction Stop | Out-Null
            } catch {
                exit 1
            }

            $ok = [OpticumeAudioLoopback]::Init()
            $inv = [System.Globalization.CultureInfo]::InvariantCulture
            $stdinReader = [System.IO.StreamReader]::new([Console]::OpenStandardInput(), [System.Text.Encoding]::UTF8)
            $readTask = $stdinReader.ReadLineAsync()
            $lastInitTry = [DateTime]::UtcNow

            while ($true) {
                $quit = $false
                while ($null -ne $readTask -and $readTask.IsCompleted) {
                    $line = $null
                    try { $line = $readTask.Result } catch { $quit = $true; break }
                    if ($null -eq $line -or $line.Trim() -eq 'QUIT') { $quit = $true; break }
                    $readTask = $stdinReader.ReadLineAsync()
                }
                if ($quit) { break }
                if (-not $ok -and ([DateTime]::UtcNow - $lastInitTry).TotalSeconds -ge 3.0) {
                    $ok = [OpticumeAudioLoopback]::Init()
                    $lastInitTry = [DateTime]::UtcNow
                }
                $b = [OpticumeAudioLoopback]::Sample()
                $ok = [OpticumeAudioLoopback]::IsHealthy()
                Write-Output ("B:" + $b[0].ToString("0.000", $inv) + "," + $b[1].ToString("0.000", $inv) + "," + $b[2].ToString("0.000", $inv) + "," + $b[3].ToString("0.000", $inv))
                [Console]::Out.Flush()
                Start-Sleep -Milliseconds 33
            }
            [OpticumeAudioLoopback]::Dispose()
            """;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicInteger generation = new AtomicInteger(0);
    private Thread workerThread;
    private Thread watchdogThread;
    private volatile Process workerProcess;
    private BufferedWriter processStdin;
    private volatile Path activeScriptPath;
    private volatile long lastConsumerUsageMs = 0L;
    private volatile long lastWorkerOutputMs = 0L;
    private volatile long lastProcessStartMs = 0L;
    private final float[] bands = new float[4];

    private AudioSpectrumBridge() {
    }

    public static AudioSpectrumBridge getInstance() {
        return INSTANCE;
    }

    public void notifyConsumerActive() {
        lastConsumerUsageMs = System.currentTimeMillis();
        ensureStarted();
    }

    public void getBands(float[] out4) {
        if (out4 == null || out4.length < 4) return;
        long age = System.currentTimeMillis() - lastWorkerOutputMs;
        synchronized (bands) {
            if (age > AUDIO_FRESH_MS) {
                for (int i = 0; i < 4; i++) {
                    bands[i] *= 0.85f;
                    if (bands[i] < 0.002f) bands[i] = 0.0f;
                    out4[i] = bands[i];
                }
            } else {
                System.arraycopy(bands, 0, out4, 0, 4);
            }
        }
    }

    public float getPeak() {
        synchronized (bands) {
            float max = bands[0];
            if (bands[1] > max) max = bands[1];
            if (bands[2] > max) max = bands[2];
            if (bands[3] > max) max = bands[3];
            return max;
        }
    }

    public boolean isWorkerAlive() {
        long ts = lastWorkerOutputMs;
        return ts > 0L && (System.currentTimeMillis() - ts) <= ALIVE_FRESH_MS;
    }

    public boolean isReceivingAudio() {
        long ts = lastWorkerOutputMs;
        return ts > 0L && (System.currentTimeMillis() - ts) <= AUDIO_FRESH_MS && getPeak() > 0.015f;
    }

    /**
     * Parses a worker output line of form {@code B:0.421,0.310,0.185,0.092}, clamping each value to {@code [0, 1]}.
     */
    public static boolean parseBandsLine(String line, float[] out4) {
        if (line == null || out4 == null || out4.length < 4) return false;
        String trimmed = line.trim();
        if (!trimmed.startsWith("B:")) return false;
        String[] parts = trimmed.substring(2).split(",");
        if (parts.length < 4) return false;
        try {
            for (int i = 0; i < 4; i++) {
                float v = Float.parseFloat(parts[i].trim());
                if (!Float.isFinite(v)) return false;
                out4[i] = Mth.clamp(v, 0.0f, 1.0f);
            }
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    /**
     * Pure-Java 4-band Goertzel magnitude analyzer ({@code 85, 320, 1200, 4200 Hz}) for unit testing and offline checks.
     */
    public static void computeGoertzelBands(float[] samples, int count, int sampleRate, float[] out4) {
        if (out4 == null || out4.length < 4) return;
        if (samples == null || count <= 0 || sampleRate <= 0) {
            out4[0] = out4[1] = out4[2] = out4[3] = 0.0f;
            return;
        }
        int n = Math.min(count, samples.length);
        for (int b = 0; b < 4; b++) {
            double omega = 2.0 * Math.PI * GOERTZEL_FREQS[b] / sampleRate;
            double coeff = 2.0 * Math.cos(omega);
            double s1 = 0.0;
            double s2 = 0.0;
            for (int i = 0; i < n; i++) {
                double s0 = samples[i] + coeff * s1 - s2;
                s2 = s1;
                s1 = s0;
            }
            double power = s1 * s1 + s2 * s2 - coeff * s1 * s2;
            float mag = power > 0.0 ? (float) (Math.sqrt(power) / (n * 0.5)) : 0.0f;
            out4[b] = Mth.clamp(mag, 0.0f, 1.0f);
        }
    }

    private synchronized void ensureStarted() {
        if (running.get()) return;
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("win")) return;

        int gen = generation.incrementAndGet();
        running.set(true);
        lastWorkerOutputMs = 0L;
        lastProcessStartMs = System.currentTimeMillis();
        workerThread = new Thread(() -> runWorkerLoop(gen), "opticume-audio-spectrum-" + gen);
        workerThread.setDaemon(true);
        workerThread.start();
        watchdogThread = new Thread(() -> runWatchdogLoop(gen), "opticume-audio-watchdog-" + gen);
        watchdogThread.setDaemon(true);
        watchdogThread.start();
    }

    private void runWatchdogLoop(int gen) {
        while (running.get() && generation.get() == gen) {
            try {
                Thread.sleep(1_000L);
            } catch (InterruptedException ignored) {
                break;
            }
            if (!running.get() || generation.get() != gen) break;
            long now = System.currentTimeMillis();
            if (now - lastConsumerUsageMs > IDLE_STOP_MS) {
                Process p;
                BufferedWriter stdinToClose;
                synchronized (this) {
                    if (generation.get() != gen) break;
                    sendCommandLocked("QUIT");
                    running.set(false);
                    generation.incrementAndGet();
                    p = workerProcess;
                    stdinToClose = processStdin;
                    workerProcess = null;
                    processStdin = null;
                }
                closeQuietly(stdinToClose);
                destroyProcess(p);
                break;
            }
            Process p = workerProcess;
            long lastActivity = Math.max(lastWorkerOutputMs, lastProcessStartMs);
            if (p != null && p.isAlive() && generation.get() == gen && lastActivity > 0L && now - lastActivity > STALE_RESTART_MS) {
                lastProcessStartMs = now;
                destroyProcess(p);
            }
        }
    }

    private void runWorkerLoop(int gen) {
        Path scriptPath;
        try {
            scriptPath = Files.createTempFile("opticume_audio_spectrum_", ".ps1");
            Files.writeString(scriptPath, PS_SCRIPT, StandardCharsets.UTF_8);
            synchronized (this) {
                activeScriptPath = scriptPath;
            }
        } catch (Exception e) {
            System.err.println("[OpticumeClient] AudioSpectrumBridge failed to prepare temp script: " + e.getMessage());
            synchronized (this) {
                if (generation.get() == gen) running.set(false);
            }
            return;
        }

        long backoffMs = 1_000L;
        float[] parsed = new float[4];

        try {
            while (running.get() && generation.get() == gen) {
                if (System.currentTimeMillis() - lastConsumerUsageMs > IDLE_STOP_MS) {
                    synchronized (this) {
                        if (generation.get() == gen) {
                            running.set(false);
                            generation.incrementAndGet();
                        }
                    }
                    break;
                }
                Process proc = null;
                try {
                    ProcessBuilder pb = new ProcessBuilder(
                            "powershell.exe",
                            "-NoProfile",
                            "-NonInteractive",
                            "-WindowStyle", "Hidden",
                            "-ExecutionPolicy", "Bypass",
                            "-File", scriptPath.toAbsolutePath().toString()
                    );
                    pb.redirectErrorStream(true);
                    proc = pb.start();
                    BufferedWriter prevStdin = null;
                    boolean stillOwner;
                    synchronized (this) {
                        stillOwner = running.get() && generation.get() == gen;
                        if (stillOwner) {
                            prevStdin = processStdin;
                            workerProcess = proc;
                            processStdin = new BufferedWriter(new OutputStreamWriter(proc.getOutputStream(), StandardCharsets.UTF_8));
                            lastProcessStartMs = System.currentTimeMillis();
                        }
                    }
                    closeQuietly(prevStdin);
                    if (!stillOwner) {
                        destroyProcess(proc);
                        break;
                    }

                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while (running.get() && generation.get() == gen && (line = reader.readLine()) != null) {
                            if (System.currentTimeMillis() - lastConsumerUsageMs > IDLE_STOP_MS) {
                                synchronized (this) {
                                    if (generation.get() == gen) {
                                        sendCommandLocked("QUIT");
                                        running.set(false);
                                        generation.incrementAndGet();
                                    }
                                }
                                break;
                            }
                            if (parseBandsLine(line, parsed)) {
                                lastWorkerOutputMs = System.currentTimeMillis();
                                synchronized (bands) {
                                    System.arraycopy(parsed, 0, bands, 0, 4);
                                }
                                backoffMs = 1_000L;
                            }
                        }
                    }
                } catch (Exception e) {
                    if (running.get() && generation.get() == gen) {
                        System.err.println("[OpticumeClient] AudioSpectrumBridge worker error: " + e.getMessage());
                    }
                } finally {
                    BufferedWriter stdinToClose = null;
                    synchronized (this) {
                        if (workerProcess == proc) {
                            workerProcess = null;
                            stdinToClose = processStdin;
                            processStdin = null;
                        }
                    }
                    closeQuietly(stdinToClose);
                    destroyProcess(proc);
                }

                if (running.get() && generation.get() == gen) {
                    try {
                        Thread.sleep(backoffMs);
                    } catch (InterruptedException ignored) {
                        break;
                    }
                    backoffMs = Math.min(8_000L, backoffMs * 2L);
                }
            }
        } finally {
            synchronized (this) {
                if (activeScriptPath == scriptPath) {
                    activeScriptPath = null;
                }
            }
            deleteScriptQuietly(scriptPath);
        }
    }

    private void sendCommandLocked(String cmd) {
        if (!running.get() || processStdin == null) return;
        try {
            processStdin.write(cmd);
            processStdin.newLine();
            processStdin.flush();
        } catch (Exception e) {
            System.err.println("[OpticumeClient] AudioSpectrumBridge sendCommand error: " + e.getMessage());
        }
    }

    private static void closeQuietly(BufferedWriter writer) {
        if (writer == null) return;
        try {
            writer.close();
        } catch (Exception e) {
            System.err.println("[OpticumeClient] AudioSpectrumBridge failed to close stdin: " + e.getMessage());
        }
    }

    private static void deleteScriptQuietly(Path path) {
        if (path == null) return;
        try {
            Files.deleteIfExists(path);
        } catch (Exception e) {
            System.err.println("[OpticumeClient] AudioSpectrumBridge failed to delete temp script: " + e.getMessage());
        }
    }

    private static void destroyProcess(Process p) {
        if (p == null) return;
        try {
            if (!p.waitFor(250, TimeUnit.MILLISECONDS)) {
                try {
                    p.descendants().forEach(ProcessHandle::destroyForcibly);
                } catch (Exception e) {
                    System.err.println("[OpticumeClient] AudioSpectrumBridge failed to terminate child processes: " + e.getMessage());
                }
                p.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            try {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
            } catch (Exception ex) {
                System.err.println("[OpticumeClient] AudioSpectrumBridge failed to terminate child processes: " + ex.getMessage());
            }
            p.destroyForcibly();
        } catch (Exception e) {
            System.err.println("[OpticumeClient] AudioSpectrumBridge destroyProcess error: " + e.getMessage());
        }
    }

    public void shutdown() {
        Process p;
        BufferedWriter stdinToClose;
        Thread wt;
        Thread wd;
        Path scriptToDelete;
        synchronized (this) {
            sendCommandLocked("QUIT");
            running.set(false);
            generation.incrementAndGet();
            p = workerProcess;
            stdinToClose = processStdin;
            workerProcess = null;
            processStdin = null;
            wt = workerThread;
            wd = watchdogThread;
            workerThread = null;
            watchdogThread = null;
            scriptToDelete = activeScriptPath;
            activeScriptPath = null;
            lastWorkerOutputMs = 0L;
            lastProcessStartMs = 0L;
        }
        closeQuietly(stdinToClose);
        destroyProcess(p);
        deleteScriptQuietly(scriptToDelete);
        synchronized (bands) {
            bands[0] = bands[1] = bands[2] = bands[3] = 0.0f;
        }
        if (wt != null) wt.interrupt();
        if (wd != null) wd.interrupt();
    }
}
