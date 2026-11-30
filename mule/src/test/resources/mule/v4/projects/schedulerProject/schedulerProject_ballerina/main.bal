import ballerina/log;
import ballerina/task;

class Job {
    *task:Job;

    public function execute() {
        log:printInfo("Cleaning up");
    }
}
