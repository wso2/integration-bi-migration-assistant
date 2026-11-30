import ballerina/task;

public function main() returns error? {
    task:JobId id = check task:scheduleJobRecurByFrequency(new Job(), 900.0);
}
