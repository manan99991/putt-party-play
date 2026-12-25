// swift-tools-version:5.9
// Group A's pure sums, built and tested on Linux. The sources are copied in from ios/HandyTools by the workflow; nothing here is a finished file.
import PackageDescription
let package = Package(name: "Logic", targets: [
    .target(name: "Logic", path: "Sources/Logic"),
    .testTarget(name: "LogicTests", dependencies: ["Logic"], path: "Tests/LogicTests"),
])
