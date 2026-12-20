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

                [Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                private interface IMMDeviceEnumerator {
                    int EnumAudioEndpoints(int dataFlow, int dwStateMask, out IntPtr ppDevices);
                    int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice ppEndpoint);
                }

                [Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                private interface IMMDevice {
                    int Activate(ref Guid iid, int dwClsCtx, IntPtr pActivationParams, [MarshalAs(UnmanagedType.IUnknown)] out object ppInterface);
                }

                [Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                private interface IAudioClient {
                    int Initialize(int shareMode, uint streamFlags, long hnsBufferDuration, long hnsPeriodicity, IntPtr pFormat, IntPtr audioSessionGuid);
                    int GetBufferSize(out uint pNumBufferFrames);
                    int GetStreamLatency(out long phnsLatency);
                    int GetCurrentPadding(out uint pNumPaddingFrames);
                    int IsFormatSupported(int shareMode, IntPtr pFormat, out IntPtr ppClosestMatch);
                    int GetMixFormat(out IntPtr ppDeviceFormat);
                    int GetDevicePeriod(out long phnsDefaultDevicePeriod, out long phnsMinimumDevicePeriod);
                    int Start();
                    int Stop();
                    int Reset();
                    int SetEventHandle(IntPtr eventHandle);
                    int GetService(ref Guid riid, [MarshalAs(UnmanagedType.IUnknown)] out object ppv);
                }

                [Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                private interface IAudioCaptureClient {
                    int GetBuffer(out IntPtr ppData, out uint pNumFramesToRead, out uint pdwFlags, out ulong pu64DevicePosition, out ulong pu64QPCPosition);
                    int ReleaseBuffer(uint numFramesRead);
                    int GetNextPacketSize(out uint pNumFramesInNextPacket);
                }

                [Guid("C02216F6-8C67-4B5B-9D00-D008E73E0064"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                private interface IAudioMeterInformation {
                    int GetPeakValue(out float pfPeak);
                }

                private static IAudioClient _audioClient;
                private static IAudioCaptureClient _captureClient;
                private static IAudioMeterInformation _meterInfo;
                private static int _channels = 2;
                private static int _sampleRate = 48000;
                private static int _bitsPerSample = 32;
                private static int _formatTag = 3;
                private static bool _loopbackOk = false;
                private static bool _meterOk = false;
                private static readonly float[] _ring = new float[RING_SIZE];
                private static int _ringIdx = 0;
                private static readonly float[] _smooth = new float[4];
                private static readonly float[] _agc = { 0.08f, 0.07f, 0.06f, 0.04f };

                public static bool Init() {
                    Dispose();
                    try {
                        var enumerator = (IMMDeviceEnumerator)(new MMDeviceEnumerator());
                        IMMDevice device;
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
                                IntPtr pFmt;
                                if (_audioClient.GetMixFormat(out pFmt) == 0 && pFmt != IntPtr.Zero) {
                                    _formatTag = Marshal.ReadInt16(pFmt, 0) & 0xFFFF;
                                    _channels = Math.Max(1, (int)Marshal.ReadInt16(pFmt, 2));
                                    _sampleRate = Math.Max(8000, Marshal.ReadInt32(pFmt, 4));
                                    _bitsPerSample = (int)Marshal.ReadInt16(pFmt, 14);
                                    int hr = _audioClient.Initialize(AUDCLNT_SHAREMODE_SHARED, AUDCLNT_STREAMFLAGS_LOOPBACK, 500000L, 0L, pFmt, IntPtr.Zero);
                                    Marshal.FreeCoTaskMem(pFmt);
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
                        return _loopbackOk || _meterOk;
                    } catch {
                        return false;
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
                                bool silent = (flags & 2u) != 0u || pData == IntPtr.Zero;
                                int frameBytes = _channels * Math.Max(1, _bitsPerSample / 8);
                                for (uint f = 0; f < frames; f++) {
                                    float mono = 0f;
                                    if (!silent) {
                                        int baseOff = (int)(f * frameBytes);
                                        if ((_formatTag == 3 || _formatTag == 0xFFFE) && _bitsPerSample == 32) {
                                            for (int ch = 0; ch < _channels; ch++) {
                                                Marshal.Copy(IntPtr.Add(pData, baseOff + ch * 4), _f4, 0, 4);
                                                mono += BitConverter.ToSingle(_f4, 0);
                                            }
                                            mono /= _channels;
                                        } else if (_formatTag == 1 && _bitsPerSample == 16) {
                                            for (int ch = 0; ch < _channels; ch++) {
                                                mono += Marshal.ReadInt16(pData, baseOff + ch * 2) / 32768f;
                                            }
                                            mono /= _channels;
                                        }
                                    }
                                    _ring[_ringIdx] = mono;
                                    _ringIdx = (_ringIdx + 1) % RING_SIZE;
                                }
                                _captureClient.ReleaseBuffer(frames);
                                gotLoopback = true;
                            }
                            if (gotLoopback || _loopbackOk) {
                                ComputeGoertzel();
                                return _smooth;
                            }
                        } catch {
                            _loopbackOk = false;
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
                        } catch {
                            _meterOk = false;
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

                public static void Dispose() {
                    _loopbackOk = false;
                    _meterOk = false;
                    try { if (_audioClient != null) _audioClient.Stop(); } catch {}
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
    private volatile long lastConsumerUsageMs = 0L;
    private volatile long lastWorkerOutputMs = 0L;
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
        lastWorkerOutputMs = System.currentTimeMillis();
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
                synchronized (this) {
                    if (generation.get() != gen) break;
                    sendCommand("QUIT");
                    running.set(false);
                    generation.incrementAndGet();
                    p = workerProcess;
                }
                destroyProcess(p);
                break;
            }
            Process p = workerProcess;
            if (p != null && p.isAlive() && generation.get() == gen && now - lastWorkerOutputMs > STALE_RESTART_MS) {
                lastWorkerOutputMs = now;
                destroyProcess(p);
            }
        }
    }

    private void runWorkerLoop(int gen) {
        Path scriptPath = Path.of(System.getProperty("java.io.tmpdir", "."), "opticume_audio_spectrum.ps1");
        try {
            Files.writeString(scriptPath, PS_SCRIPT, StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
            synchronized (this) {
                if (generation.get() == gen) running.set(false);
            }
            return;
        }

        long backoffMs = 1_000L;
        float[] parsed = new float[4];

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
                boolean stillOwner;
                synchronized (this) {
                    stillOwner = running.get() && generation.get() == gen;
                    if (stillOwner) {
                        workerProcess = proc;
                        processStdin = new BufferedWriter(new OutputStreamWriter(proc.getOutputStream(), StandardCharsets.UTF_8));
                        lastWorkerOutputMs = System.currentTimeMillis();
                    }
                }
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
                                    sendCommand("QUIT");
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
            } catch (Throwable ignored) {
            } finally {
                synchronized (this) {
                    if (workerProcess == proc) {
                        workerProcess = null;
                        processStdin = null;
                    }
                }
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
    }

    private synchronized void sendCommand(String cmd) {
        if (!running.get() || processStdin == null) return;
        try {
            processStdin.write(cmd);
            processStdin.newLine();
            processStdin.flush();
        } catch (Throwable ignored) {
        }
    }

    private static void destroyProcess(Process p) {
        if (p == null) return;
        try {
            if (!p.waitFor(250, TimeUnit.MILLISECONDS)) {
                p.destroyForcibly();
            }
        } catch (InterruptedException ignored) {
            p.destroyForcibly();
        } catch (Throwable ignored) {
        }
    }

    public synchronized void shutdown() {
        sendCommand("QUIT");
        running.set(false);
        generation.incrementAndGet();
        Process p = workerProcess;
        workerProcess = null;
        processStdin = null;
        destroyProcess(p);
        synchronized (bands) {
            bands[0] = bands[1] = bands[2] = bands[3] = 0.0f;
        }
        if (workerThread != null) workerThread.interrupt();
        if (watchdogThread != null) watchdogThread.interrupt();
    }
}
