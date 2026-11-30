import ballerina/lang.runtime;
import ballerina/log;
import ballerina/task;

public type Context record {|
    anydata payload = ();
|};

configurable string cleanup_startDelay = ?;
configurable string cleanup_frequency = ?;

class Job {
    *task:Job;

    public function execute() {
        log:printInfo("Cleaning up");
    }
}

public function main() returns error? {
    runtime:sleep((check decimal:fromString(cleanup_startDelay)) * 60d);
    task:JobId id = check task:scheduleJobRecurByFrequency(new Job(), (check decimal:fromString(cleanup_frequency)) * 60d);
}
