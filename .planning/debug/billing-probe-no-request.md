---
status: fixed_awaiting_ci
trigger: "BillingProbeTest.dropAfterBodySendsAllOnce red once on 2026-12-31: no request"
created: 2027-01-01
updated: 2027-01-01
commits: [8d549a5 (the test double)]
---

# Debug: billing-probe-no-request

## In plain words

The fault was in the test's fake server, not in the probe and not in the app.

The fake server asked macOS for "any free port, on every address". macOS counts a port as free for that even when another program already listens on it on 127.0.0.1 alone. The probe then connects to 127.0.0.1, and macOS gives the connection to the program with the narrower address: the other one. The probe sends its 300,001 bytes there and rightly says so. The fake server waits 20 seconds for a connection that it never gets.

Such programs are always there on a developer's Mac: every Gradle daemon is one. Each new fake server hits one with a chance of (number of such ports) / 16,384.

The fake server now asks for a port on 127.0.0.1 alone. macOS then refuses a port that is taken there.

## Symptoms

- expected: the fake server hands over one whole request after `send(Break.DROPPED…)`.
- actual: `java.lang.AssertionError: no request`, from `next()`, reached from `dropAfterBodySendsAllOnce`, one line after the probe had said 300,001 bytes.
- started: once, 2026-12-31 08:44:59Z, source unchanged, 12 repeats green. See "One unexplained red run" in `03-08-SUMMARY.md`.

## Repro

**One port, no luck needed** (plain Java 21, nothing of the project). `java OnePort.java` is the double as it was: red 10 of 10. `java OnePort.java fixed` is the double as it is: green 10 of 10.

```java
import java.net.*;

/** java OnePort.java: as the double was. java OnePort.java fixed: as it is now. The neighbour stands for another program. */
class OnePort {
    public static void main(String[] a) throws Exception {
        InetAddress local = InetAddress.getByName("127.0.0.1");
        try (ServerSocket neighbour = new ServerSocket(0, 50, local)) {
            int port = neighbour.getLocalPort();
            try (ServerSocket mine = a.length == 0 ? new ServerSocket(port) : new ServerSocket(port, 50, local); Socket probe = new Socket("127.0.0.1", port)) {
                probe.getOutputStream().write(new byte[300_001]);
                mine.setSoTimeout(2_000);
                mine.accept();
                System.out.println("GREEN: the server got the connection");
            } catch (BindException e) {
                System.out.println("GREEN: this port is refused, so port 0 never gives it out: " + e.getMessage());
            } catch (SocketTimeoutException e) {
                System.out.println("RED: 300001 bytes sent, and the server got no connection");
                System.exit(1);
            }
        }
    }
}
```

**The real case, unchanged, many times in one JVM.** It needs no help: the programs that run on the Mac anyway are enough.

```
scripts/gw :desktopApp:proofRunnerInstall -PproofRun=race
java -cp "desktopApp/build/proof-runner/race/lib/*" Loop.java 50000 100
```

```java
import java.util.concurrent.atomic.*;
import org.junit.runner.*;

/** Loop.java <runs> <threads>: the compiled case, unchanged, many times in one JVM. */
class Loop {
    public static void main(String[] a) throws Exception {
        Class<?> c = Class.forName("com.markxailabs.markora.desktop.transcribe.BillingProbeTest");
        AtomicInteger left = new AtomicInteger(Integer.parseInt(a[0])), red = new AtomicInteger();
        Thread[] all = new Thread[Integer.parseInt(a[1])];
        for (int i = 0; i < all.length; i++) (all[i] = new Thread(() -> {
            while (left.getAndDecrement() > 0) for (var f : new JUnitCore().run(Request.method(c, "dropAfterBodySendsAllOnce")).getFailures()) {
                red.incrementAndGet();
                System.out.println(f.getMessage());
            }
        })).start();
        for (Thread t : all) t.join();
        System.out.println("red " + red + " of " + a[0]);
        System.exit(red.get() == 0 ? 0 : 1);
    }
}
```

## Evidence

Measured on 2027-01-01, macOS 27.3, JDK 21. During all of it five ports of the range 49152 to 65535 were held on 127.0.0.1 alone: three by a desktop app, two by Java processes. All runs used 100 threads, except the first with 30.

| Double | Runs | Red | Red on a port another program held | Green on such a port |
|---|---|---|---|---|
| as it was | 3,000 | 0 | not read | not read |
| as it was | 30,000 | 7 | not read | not read |
| as it was | 50,000 | 16 | 16 | 0 |
| as it was, 30 CPU burners (load 39) | 30,000 | 6 | 6 | 0 |
| as it was, with the loop printed above | 20,000 | 7 | not read | not read |
| **as it was, in all** | **133,000** | **36** (41 expected from 5 / 16,384) | **22 of 22 read** | **0** |
| fixed | 50,000 | 0 | no such port was given out | 0 |
| fixed, 30 CPU burners (load 42) | 30,000 | 0 | no such port was given out | 0 |
| fixed, with the loop printed above | 2,000 | 0 | not read | not read |
| **fixed, in all** | **82,000** | **0** (25 expected if nothing had changed) | | |

Every red was `no request` from `next()`, reached from the line after the probe had said 300,001 bytes.

| What macOS gives out for port 0 | Landed on one of the five ports |
|---|---|
| on every address | 92 of 300,000 (92 expected) |
| on 127.0.0.1 | 0 of 300,000 |

The probe says "300,001 sent" also when the other program never accepts the connection: the system's own buffers take it all. So the assertion before `next()` cannot notice.

## Eliminated

Ranked before the first was tested. In the 160,000 runs whose ports were read, no red came from anything but a taken port; another cause would have to be rarer than about 1 in 50,000 runs (95 %).

| Theory | What speaks against it |
|---|---|
| The accept loop died in silence | It would be red on ordinary ports: 0 in 160,000. A close before the accept: 1,500 of 1,500 whole |
| A thread of the server died, or returned without an entry | No uncaught exception in any run where one was listened for (193,000) |
| The close lost bytes, or the end never came | Real probe, 1,500 runs for each of eight rows: 300 ms before the accept, before the first read, inside the body, and all three; receive buffer as is, 1 KB, 4 MB. 12,000 of 12,000 had the whole body and its end |
| The Mac was too busy for 20 seconds | At load 39 to 42 no more red than without load (6 of 30,000, all on taken ports) |

## Root cause

`BillingProbeTest.Server` bound with `createServerSocket(0)`, that is on every address, while its clients go to 127.0.0.1. Java sets SO_REUSEADDR on a server socket; on macOS that lets "every address" and "127.0.0.1" stand side by side on one port, and the narrower one gets the connections.

- candidate causes: code (the bind without an address) and environment (another program on 127.0.0.1 in the same range).
- and_gate: yes, both are needed. Only the code is ours to change.

## Resolution

- fix, `8d549a5`: the fake server binds to 127.0.0.1. So does the "closed port" in `keyNeverPrinted`, which asked for a port in the same way and expects that nobody answers there. Only the test file changed. No assertion, wait, repeat or skip changed; `BillingProbe.kt` is byte for byte the same.
- all other servers in the repository's tests (`LocalDeepgram`, `Log`, `ProofReportTest`, `RunReportTest`) and the app's own sign-in server already bind to 127.0.0.1.

The case still fails when the probe is wrong. Six faults were planted in the probe for this and taken out again; the fixed double, 20 runs each:

| The probe | Red | Message |
|---|---|---|
| unharmed | 0 of 20 | |
| never connects, but says 300,001 | 20 of 20 | no request |
| connects and sends nothing | 20 of 20 | no request |
| sends half | 20 of 20 | expected size 300001, actual 150000 |
| leaves out the last byte | 20 of 20 | expected size 300001, actual 300000 |
| sends the request twice | 20 of 20 | from `noMore()`: not null |
| sends the body twice in one request | 20 of 20 | expected size 300001, actual 600002 |

`JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true scripts/gw :desktopApp:jvmTest --tests '*BillingProbeTest' --tests '*SpendLedgerTest' --rerun`: exit 0, 25 and 13 cases, none skipped.

## What is not proven

- **That this was the cause on 2026-12-31.** The port of that run was not kept. What is shown: the same case, unchanged, goes red with the same message from the same lines, and in 160,000 runs from no other cause. It was a rare hit: about 1 in 3,300 for this one case with five such ports, about 1 in 360 for any of the nine ports that one run of the class asks for.
- **Linux.** Not measured here. By its rules the system refuses "every address" on a port where somebody already listens, which would fit CI never having been red there.
- CI on the fix is the orchestrator's.

## Prevention

- why not caught: the fault is not in what the test says but in who else runs on the Mac. No gate looks at that.
- recurrence guard: the comment at `LOCAL` in `BillingProbeTest` says why the address is there. No lint was added: two places had it, both fixed. If it comes back, a scan for `ServerSocket(0)` and `createServerSocket(0)` is the check to add.
- nothing was sent to Deepgram and no key was read. In the red runs the probe's made-up request (random bytes, a made-up key) went to the other programs on this Mac.
