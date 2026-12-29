#pragma once

namespace flight {

/// @requirements(
///     value = ["QVLX-SRS-034", "KAN-34"],
///     description = "Starts the flight engine control sequence",
///     classification = "A"
/// )
class Engine {
public:
    Engine() noexcept = default;

    /// @requirements("QVLX-SRS-035", classification = "B")
    void start();

private:
    int sequence_ = 0;
};

}  // namespace flight
