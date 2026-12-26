| Case | j2-2.9.0 | j3-3.0.0 | j2-2.9.0+j3-3.0.0 | j2-2.23.0 | j3-3.3.0 | j2-2.23.0+j3-3.3.0 | no-jackson | no-jackson-java8 | j2-2.23.0-java8 | Cells agree |
|---|---|---|---|---|---|---|---|---|---|---|
| `scalars · config` | YamlConfiguration:ScalarProbe | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/j3-3.0.0/scalars.yaml | YamlConfiguration:ScalarProbe | YamlConfiguration:ScalarProbe | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/j3-3.3.0/scalars.yaml | YamlConfiguration:ScalarProbe | - | - | YamlConfiguration:ScalarProbe | **NO** |
| `scalars · monitorInterval: 30` | 30 | 0 | 30 | 30 | 0 | 30 | - | - | 30 | **NO** |
| `scalars · additivity: y` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "y"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'y'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: Y` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "Y"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'Y'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: yes` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: "yes"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'yes'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: Yes` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: "Yes"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'Yes'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: YES` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: "YES"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'YES'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: n` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "n"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'n'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: N` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "N"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'N'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: no` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "no"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'no'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: No` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "No"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'No'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: NO` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "NO"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'NO'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: true` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: "true"` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: 'true'` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: True` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: "True"` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: 'True'` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: TRUE` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: "TRUE"` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: 'TRUE'` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: false` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "false"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'false'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: False` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "False"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'False'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: FALSE` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "FALSE"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'FALSE'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: on` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: "on"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'on'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: On` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: "On"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'On'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: ON` | true | MISSING | true | true | MISSING | true | - | - | true | **NO** |
| `scalars · additivity: "ON"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'ON'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: off` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "off"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'off'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: Off` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "Off"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'Off'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: OFF` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: "OFF"` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: 'OFF'` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: ${sys:probe.yes} (=yes)` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · Property country (String value)` | false | ${country} | false | false | ${country} | false | - | - | false | **NO** |
| `scalars · Property answer (String value)` | false | ${answer} | false | false | ${answer} | false | - | - | false | **NO** |
| `scalars · Property switch (String value)` | true | ${switch} | true | true | ${switch} | true | - | - | true | **NO** |
| `scalars · Property flag (String value)` | true | ${flag} | true | true | ${flag} | true | - | - | true | **NO** |
| `scalars · Property letter (String value)` | y | ${letter} | y | y | ${letter} | y | - | - | y | **NO** |
| `scalars · Property quoted (String value)` | yes | ${quoted} | yes | yes | ${quoted} | yes | - | - | yes | **NO** |
| `scalars · additivity: yEs` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · additivity: " yes "` | false | MISSING | false | false | MISSING | false | - | - | false | **NO** |
| `scalars · appender names (one is `name: yes`)` | [F1, FO, N2, RW, true] | [DefaultConsole-2] | [F1, FO, N2, RW, true] | [F1, FO, N2, RW, true] | [DefaultConsole-2] | [F1, FO, N2, RW, true] | - | - | [F1, FO, N2, RW, true] | **NO** |
| `scalars · Root AppenderRef ref: yes` | true | - | true | true | - | true | - | - | true | yes |
| `scalars · Root appenders attached` | [true] | - | [true] | [true] | - | [true] | - | - | [true] | yes |
| `scalars · Logger `name: on` stored as` | true | - | true | true | - | true | - | - | true | yes |
| `scalars · Logger includeLocation: yes` | true | - | true | true | - | true | - | - | true | yes |
| `scalars · Logger includeLocation: no` | false | - | false | false | - | false | - | - | false | yes |
| `scalars · Logger level: off` | ERROR | - | ERROR | ERROR | - | ERROR | - | - | ERROR | yes |
| `scalars · RegexFilter useRawMsg: yes` | useRaw=true, pattern=.* | - | useRaw=true, pattern=.* | useRaw=true, pattern=.* | - | useRaw=true, pattern=.* | - | - | useRaw=true, pattern=.* | yes |
| `scalars · Failover ignoreExceptions: no (String attribute)` | false | - | false | false | - | false | - | - | false | yes |
| `scalars · Rewrite ignoreExceptions: no (String attribute)` | false | - | false | false | - | false | - | - | false | yes |
| `scalars · File append: yes` | true | - | true | true | - | true | - | - | true | yes |
| `scalars · File immediateFlush: off` | false | - | false | false | - | false | - | - | false | yes |
| `scalars · File createOnDemand: Yes` | true | - | true | true | - | true | - | - | true | yes |
| `scalars · File ignoreExceptions: No` | false | - | false | false | - | false | - | - | false | yes |
| `scalars · PatternLayout header: yes (String attribute)` | true | - | true | true | - | true | - | - | true | yes |
| `reporter · config` | YamlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/j2-2.9.0/log4j2.yaml | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/j3-3.0.0/log4j2.yaml | YamlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/j2-2.9.0+j3-3.0.0/log4j2.yaml | YamlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/j2-2.23.0/log4j2.yaml | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/j3-3.3.0/log4j2.yaml | YamlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/j2-2.23.0+j3-3.3.0/log4j2.yaml | - | - | - | **NO** |
| `reporter · app.log (additivity: yes; 2 lines = true)` | [org.example.Service m, org.example.Service m] | [] | [org.example.Service m, org.example.Service m] | [org.example.Service m, org.example.Service m] | [] | [org.example.Service m, org.example.Service m] | - | - | - | **NO** |
| `reporter · seed.log (append: yes; [seed, appended] = true)` | [seed, appended] | [seed] | [seed, appended] | [seed, appended] | [seed] | [seed, appended] | - | - | - | **NO** |
| `composite · config` | CompositeConfiguration:CompositeProbe | CompositeConfiguration:Default@d6da883 | CompositeConfiguration:CompositeProbe | CompositeConfiguration:CompositeProbe | CompositeConfiguration:Default@d6da883 | CompositeConfiguration:CompositeProbe | - | - | - | **NO** |
| `composite · composite additivity: yes` | true | MISSING | true | true | MISSING | true | - | - | - | **NO** |
| `composite · composite additivity: true` | true | MISSING | true | true | MISSING | true | - | - | - | **NO** |
| `composite · composite includeLocation: yes` | true | MISSING | true | true | MISSING | true | - | - | - | **NO** |
| `composite · composite File append: yes` | true | MISSING | true | true | MISSING | true | - | - | - | **NO** |
| `formats · xml config` | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | XmlConfiguration:XmlProbe | - | yes |
| `formats · xml additivity yes` | false | false | false | false | false | false | false | false | - | yes |
| `formats · xml additivity on` | false | false | false | false | false | false | false | false | - | yes |
| `formats · xml additivity true` | true | true | true | true | true | true | true | true | - | yes |
| `formats · xml includeLocation yes` | false | false | false | false | false | false | false | false | - | yes |
| `formats · json config` | JsonConfiguration:JsonProbe | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/j3-3.0.0/f.json | JsonConfiguration:JsonProbe | JsonConfiguration:JsonProbe | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/j3-3.3.0/f.json | JsonConfiguration:JsonProbe | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/no-jackson/f.json | XmlConfiguration:$HOME/apache/log4j-fix-lab/repros/pr-4514/output/2.26.1/no-jackson-java8/f.json | - | **NO** |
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
| `scalars` | - | JVM-EXIT-NONZERO | - | - | JVM-EXIT-NONZERO | - | - | - | - | yes |
