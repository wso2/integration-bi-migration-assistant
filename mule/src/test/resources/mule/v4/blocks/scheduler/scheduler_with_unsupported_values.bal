import ballerina/lang.runtime;
import ballerina/log;
import ballerina/task;

public type Context record {|
    anydata payload = ();
|};

class Job {
    *task:Job;

    public function execute() {
        log:printInfo("Cleaning up");
    }
}

public function main() returns error? {
    // TODO: unsupported timeUnit '${cleanup.unit}', assuming SECONDS

    // TODO: unsupported scheduler startDelay '#[p('cleanup.delay')]', using 0.0 seconds
    runtime:sleep(0.0);
    // TODO: unsupported scheduler frequency '${cleanup.base}${cleanup.suffix}', using 60.0 seconds
    task:JobId id = check task:scheduleJobRecurByFrequency(new Job(), 60.0);
}
