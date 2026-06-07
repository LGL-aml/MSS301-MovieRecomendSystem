import os
import re
dirs = ["api-gateway", "discovery-server", "iam-service", "core-service", "user-service", "monitoring-service"]
new_parent = """    <parent>
        <groupId>com.ecommerce</groupId>
        <artifactId>movie-recommendation-system</artifactId>
        <version>1.0.0-SNAPSHOT</version>
        <relativePath>../pom.xml</relativePath>
    </parent>"""
for d in dirs:
    pom_path = os.path.join(d, "pom.xml")
    if not os.path.exists(pom_path): continue
    with open(pom_path, "r") as f:
        content = f.read()
    # Replacing the whole parent block
    content = re.sub(r'\s*<parent>.*?</parent>', '\n' + new_parent, content, flags=re.DOTALL)
    with open(pom_path, "w") as f:
        f.write(content)
