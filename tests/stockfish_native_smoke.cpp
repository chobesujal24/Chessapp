// Host-side UCI smoke test for the same vendored Stockfish shims used by Android.
#include <chrono>
#include <condition_variable>
#include <cstring>
#include <deque>
#include <iostream>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <unistd.h>

#ifdef STOCKFISH_LITE
#define FN(name) stockfish_light_##name
#else
#define FN(name) stockfish_##name
#endif
extern "C" { int FN(init)(); int FN(main)(); ssize_t FN(stdin_write)(char*); char* FN(stdout_read)(); }

int main(int argc, char** argv) {
    if (FN(init)() != 0) return 1;
    std::mutex mutex;
    std::condition_variable cv;
    std::deque<std::string> queue;
    bool finished = false;
    std::thread engine([] { FN(main)(); });
    std::thread reader([&] {
        std::string pending;
        while (char* chunk = FN(stdout_read)()) {
            pending += chunk;
            size_t end;
            while ((end = pending.find('\n')) != std::string::npos) {
                { std::lock_guard<std::mutex> lock(mutex); queue.push_back(pending.substr(0, end)); }
                pending.erase(0, end + 1);
                cv.notify_one();
            }
        }
        { std::lock_guard<std::mutex> lock(mutex); finished = true; }
        cv.notify_one();
    });
    auto send = [](std::string line) {
        line += '\n';
        if (FN(stdin_write)(line.data()) != static_cast<ssize_t>(line.size())) throw std::runtime_error("UCI write failed");
    };
    std::string transcript;
    auto wait = [&](const std::string& prefix) {
        auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(60);
        std::unique_lock<std::mutex> lock(mutex);
        for (;;) {
            if (!cv.wait_until(lock, deadline, [&]{ return !queue.empty() || finished; })) throw std::runtime_error("UCI timed out: " + prefix);
            if (queue.empty()) throw std::runtime_error("Engine exited");
            auto line = queue.front(); queue.pop_front();
            transcript += line + "\n";
            if (line.rfind(prefix, 0) == 0) return line;
        }
    };
    int result = 0;
    try {
        send("uci"); wait("uciok");
        if (transcript.find("Stockfish 19") == std::string::npos) throw std::runtime_error("Wrong engine version");
#ifndef STOCKFISH_LITE
        if (argc != 2) throw std::runtime_error("Missing Full NNUE path");
        send(std::string("setoption name EvalFile value ") + argv[1]);
#endif
        send("setoption name Threads value 1");
        send("setoption name Hash value 16");
        send("setoption name MultiPV value 2");
        send("isready"); wait("readyok");
        send("position startpos"); send("go depth 6"); wait("bestmove ");
        if (transcript.find("multipv 2") == std::string::npos) throw std::runtime_error("Missing MultiPV output");
        send("position startpos moves e2e4 e7e5"); send("go infinite");
        std::this_thread::sleep_for(std::chrono::milliseconds(50));
        send("stop"); wait("bestmove ");
        send("setoption name UCI_Chess960 value true"); send("setoption name MultiPV value 1");
        send("isready"); wait("readyok");
        send("position fen r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
        send("go depth 3 searchmoves e1h1");
        if (wait("bestmove ").find("bestmove e1h1") != 0) throw std::runtime_error("Chess960 castling failed");
        std::cerr << "Stockfish 19 " << (argc == 2 ? "Full" : "Lite") << ": handshake, MultiPV, stop/restart and Chess960 passed\n";
    } catch (const std::exception& error) {
        std::cerr << error.what() << "\n" << transcript;
        result = 1;
    }
    try { send("stop"); send("quit"); } catch (...) {}
    engine.join(); reader.join();
    return result;
}
