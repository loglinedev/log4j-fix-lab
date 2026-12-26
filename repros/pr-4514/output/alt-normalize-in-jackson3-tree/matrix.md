| Case | j2-2.9.0 | j3-3.0.0 | j2-2.9.0+j3-3.0.0 | j2-2.23.0 | j3-3.3.0 | j2-2.23.0+j3-3.3.0 | no-jackson | no-jackson-java8 | j2-2.23.0-java8 | Cells agree |
|---|---|---|---|---|---|---|---|---|---|---|
| `scalars · config` | YamlConfiguration:ScalarProbe | Jackson3YamlConfiguration:ScalarProbe | Jackson3YamlConfiguration:ScalarProbe | YamlConfiguration:ScalarProbe | Jackson3YamlConfiguration:ScalarProbe | Jackson3YamlConfiguration:ScalarProbe | - | - | YamlConfiguration:ScalarProbe | **NO** |
| `scalars · monitorInterval: 30` | 30 | 30 | 30 | 30 | 30 | 30 | - | - | 30 | yes |
| `scalars · additivity: y` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: "y"` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: 'y'` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: Y` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: "Y"` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: 'Y'` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: yes` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: "yes"` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: 'yes'` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: Yes` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: "Yes"` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: 'Yes'` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: YES` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: "YES"` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: 'YES'` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: n` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: "n"` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: 'n'` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: N` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: "N"` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: 'N'` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: no` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: "no"` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: 'no'` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: No` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: "No"` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: 'No'` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: NO` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: "NO"` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: 'NO'` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: true` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: "true"` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: 'true'` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: True` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: "True"` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: 'True'` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: TRUE` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: "TRUE"` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: 'TRUE'` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: false` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: "false"` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: 'false'` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: False` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: "False"` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: 'False'` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: FALSE` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: "FALSE"` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: 'FALSE'` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: on` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: "on"` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: 'on'` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: On` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: "On"` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: 'On'` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: ON` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · additivity: "ON"` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: 'ON'` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: off` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: "off"` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: 'off'` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: Off` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: "Off"` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: 'Off'` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: OFF` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: "OFF"` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: 'OFF'` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · additivity: ${sys:probe.yes} (=yes)` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · Property country (String value)` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · Property answer (String value)` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · Property switch (String value)` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · Property flag (String value)` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · Property letter (String value)` | y | true | true | y | true | true | - | - | y | **NO** |
| `scalars · Property quoted (String value)` | yes | true | true | yes | true | true | - | - | yes | **NO** |
| `scalars · additivity: yEs` | false | true | true | false | true | true | - | - | false | **NO** |
| `scalars · additivity: " yes "` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · appender names (one is `name: yes`)` | [F1, FO, N2, RW, true] | [F1, FO, N2, RW, true] | [F1, FO, N2, RW, true] | [F1, FO, N2, RW, true] | [F1, FO, N2, RW, true] | [F1, FO, N2, RW, true] | - | - | [F1, FO, N2, RW, true] | yes |
| `scalars · Root AppenderRef ref: yes` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · Root appenders attached` | [true] | [true] | [true] | [true] | [true] | [true] | - | - | [true] | yes |
| `scalars · Logger `name: on` stored as` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · Logger includeLocation: yes` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · Logger includeLocation: no` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · Logger level: off` | ERROR | ERROR | ERROR | ERROR | ERROR | ERROR | - | - | ERROR | yes |
| `scalars · RegexFilter useRawMsg: yes` | useRawMessage=true, pattern=.* | useRawMessage=true, pattern=.* | useRawMessage=true, pattern=.* | useRawMessage=true, pattern=.* | useRawMessage=true, pattern=.* | useRawMessage=true, pattern=.* | - | - | useRawMessage=true, pattern=.* | yes |
| `scalars · Failover ignoreExceptions: no (String attribute)` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · Rewrite ignoreExceptions: no (String attribute)` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · File append: yes` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · File immediateFlush: off` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · File createOnDemand: Yes` | true | true | true | true | true | true | - | - | true | yes |
| `scalars · File ignoreExceptions: No` | false | false | false | false | false | false | - | - | false | yes |
| `scalars · PatternLayout header: yes (String attribute)` | true | true | true | true | true | true | - | - | true | yes |
| `reporter · config` | YamlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/alt-normalize-in-jackson3-tree/j2-2.9.0/log4j2.yaml | Jackson3YamlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/alt-normalize-in-jackson3-tree/j3-3.0.0/log4j2.yaml | Jackson3YamlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/alt-normalize-in-jackson3-tree/j2-2.9.0+j3-3.0.0/log4j2.yaml | YamlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/alt-normalize-in-jackson3-tree/j2-2.23.0/log4j2.yaml | Jackson3YamlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/alt-normalize-in-jackson3-tree/j3-3.3.0/log4j2.yaml | Jackson3YamlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/alt-normalize-in-jackson3-tree/j2-2.23.0+j3-3.3.0/log4j2.yaml | - | - | - | **NO** |
| `reporter · app.log (additivity: yes; 2 lines = true)` | [org.example.Service m, org.example.Service m] | [org.example.Service m, org.example.Service m] | [org.example.Service m, org.example.Service m] | [org.example.Service m, org.example.Service m] | [org.example.Service m, org.example.Service m] | [org.example.Service m, org.example.Service m] | - | - | - | yes |
| `reporter · seed.log (append: yes; [seed, appended] = true)` | [seed, appended] | [seed, appended] | [seed, appended] | [seed, appended] | [seed, appended] | [seed, appended] | - | - | - | yes |
| `composite · config` | CompositeConfiguration:CompositeProbe | CompositeConfiguration:CompositeProbe | CompositeConfiguration:CompositeProbe | CompositeConfiguration:CompositeProbe | CompositeConfiguration:CompositeProbe | CompositeConfiguration:CompositeProbe | - | - | - | yes |
| `composite · composite additivity: yes` | true | true | true | true | true | true | - | - | - | yes |
| `composite · composite additivity: true` | true | true | true | true | true | true | - | - | - | yes |
| `composite · composite includeLocation: yes` | true | true | true | true | true | true | - | - | - | yes |
| `composite · composite File append: yes` | true | true | true | true | true | true | - | - | - | yes |
| `formats · xml config` | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | - | yes |
| `formats · xml additivity yes` | false | false | false | false | false | false | false | false | - | yes |
| `formats · xml additivity on` | false | false | false | false | false | false | false | false | - | yes |
| `formats · xml additivity true` | true | true | true | true | true | true | true | true | - | yes |
| `formats · xml includeLocation yes` | false | false | false | false | false | false | false | false | - | yes |
| `formats · json config` | JsonConfiguration:JsonProbe | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/alt-normalize-in-jackson3-tree/j3-3.0.0/f.json | JsonConfiguration:JsonProbe | JsonConfiguration:JsonProbe | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/alt-normalize-in-jackson3-tree/j3-3.3.0/f.json | JsonConfiguration:JsonProbe | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/alt-normalize-in-jackson3-tree/no-jackson/f.json | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/alt-normalize-in-jackson3-tree/no-jackson-java8/f.json | - | **NO** |
| `formats · json additivity yes` | false | MISSING | false | false | MISSING | false | MISSING | MISSING | - | **NO** |
| `formats · json additivity on` | false | MISSING | false | false | MISSING | false | MISSING | MISSING | - | **NO** |
| `formats · json additivity true` | true | MISSING | true | true | MISSING | true | MISSING | MISSING | - | **NO** |
| `formats · json additivity bool` | true | MISSING | true | true | MISSING | true | MISSING | MISSING | - | **NO** |
| `formats · json includeLocation yes` | false | MISSING | false | false | MISSING | false | MISSING | MISSING | - | **NO** |
| `formats · properties config` | PropertiesConfiguration:PropsProbe | PropertiesConfiguration:PropsProbe | PropertiesConfiguration:PropsProbe | PropertiesConfiguration:PropsProbe | PropertiesConfiguration:PropsProbe | PropertiesConfiguration:PropsProbe | PropertiesConfiguration:PropsProbe | PropertiesConfiguration:PropsProbe | - | yes |
| `formats · properties additivity yes` | false | false | false | false | false | false | false | false | - | yes |
| `formats · properties additivity on` | false | false | false | false | false | false | false | false | - | yes |
| `formats · properties additivity true` | true | true | true | true | true | true | true | true | - | yes |
| `formats · properties includeLocation yes` | false | false | false | false | false | false | false | false | - | yes |
