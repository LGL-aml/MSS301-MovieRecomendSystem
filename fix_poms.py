import os
import xml.etree.ElementTree as ET
# Enable namespace preservation if possible, or just string manipulation
# Actually, minidom/ET ruins formatting. Let's use clean python string replace.
import re
dirs = ["api-gateway", "discovery-server", "iam-service", "core-service", "user-service", "monitoring-service"]
for d in dirs:
    pom_path = os.path.join(d, "pom.xml")
    if not os.path.exists(pom_path): continue
    with open(pom_path, "r") as f:
        content = f.read()
    # We need to replace the parent section.
    # We find <parent> ... </parent>
    parent_pattern = re.compile(r'<parent>.*?</parent>', re.DOTALL)
    new_parent = """<parent>
        <groupId>com.ecommerce</groupId>
        <artifactId>movie-recommendation-system</artifactId>
        <version>1.0.0-SNAPSHOT</version>
        <relativePath>../pom.xml</relativePath>
    </parent>"""
    content = parent_pattern.sub(new_parent, content)
    with open(pom_path, "w") as f:
        f.write(content)
