/*
 *  Copyright (c) 2025, WSO2 LLC. (http://www.wso2.com).
 *
 *  WSO2 LLC. licenses this file to you under the Apache License,
 *  Version 2.0 (the "License"); you may not use this file except
 *  in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package mule.v4.blocks;

import org.testng.annotations.Test;

public class FileListenerTest extends AbstractBlockTest {

    @Test
    public void testBasicFileListener() {
        testMule4ToBal("file-listener/basic_file_listener.xml", "file-listener/basic_file_listener.bal");
    }

    @Test
    public void testFileListenerWithHardcodeWorkingDir() {
        testMule4ToBal("file-listener/hardocoded_file_listener.xml", "file-listener/hardocoded_file_listener.bal");
    }

    @Test
    public void testFileListenerMatchAll() {
        testMule4ToBal("file-listener/file_listener.xml", "file-listener/file_listener.bal");
    }

    @Test
    public void testFileListenerBraceAlternatives() {
        testMule4ToBal("file-listener/brace_alternatives_file_listener.xml",
                "file-listener/brace_alternatives_file_listener.bal");
    }

    @Test
    public void testFileListenerWithHyphenatedConfigName() {
        testMule4ToBal("file-listener/file_listener_hyphenated_config.xml",
                "file-listener/file_listener_hyphenated_config.bal");
    }

    @Test
    public void testFileListenerWithDigitPrefixedConfigName() {
        testMule4ToBal("file-listener/file_listener_digit_prefixed_config.xml",
                "file-listener/file_listener_digit_prefixed_config.bal");
    }

    @Test
    public void testFileListenersWithCollidingConfigNames() {
        testMule4ToBal("file-listener/file_listener_colliding_config_names.xml",
                "file-listener/file_listener_colliding_config_names.bal");
    }
}
