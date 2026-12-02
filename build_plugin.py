import os
import subprocess
import zipfile
import sys

def main():
    root = os.path.dirname(os.path.abspath(__file__))
    libs_dir = os.path.join(root, "libs")
    src_dir = os.path.join(root, "src", "main", "java")
    res_dir = os.path.join(root, "src", "main", "resources")
    bin_dir = os.path.join(root, "bin")
    out_jar = os.path.join(root, "SoulStone-1.0.0.jar")

    java_exe = r"C:\Users\zodexsleepyss\AppData\Roaming\ModrinthApp\meta\java_versions\zulu25.38.201-ca-jre25.0.5.1-win_x64\bin\java.exe"
    ecj_jar = os.path.join(libs_dir, "ecj.jar")

    if not os.path.exists(java_exe):
        print(f"Error: Java executable not found at {java_exe}")
        sys.exit(1)

    if not os.path.exists(ecj_jar):
        print(f"Error: ECJ compiler not found at {ecj_jar}")
        sys.exit(1)

    if os.path.exists(bin_dir):
        import shutil
        shutil.rmtree(bin_dir)
    os.makedirs(bin_dir, exist_ok=True)

    # 1. Collect CP jars
    cp_jars = []
    for f in os.listdir(libs_dir):
        if f.endswith(".jar") and f != "ecj.jar":
            cp_jars.append(os.path.join(libs_dir, f))
    cp_str = ";".join(cp_jars)

    # 2. Collect Java sources
    java_files = []
    for dirpath, _, filenames in os.walk(src_dir):
        for f in filenames:
            if f.endswith(".java"):
                java_files.append(os.path.join(dirpath, f))

    print(f"Found {len(java_files)} Java files to compile.")

    # 3. Compile with ECJ
    cmd = [
        java_exe,
        "-jar", ecj_jar,
        "-cp", cp_str,
        "-encoding", "UTF-8",
        "-17",
        "-nowarn",
        "-d", bin_dir
    ] + java_files

    print("Compiling with ECJ (Java 17 target, UTF-8)...")
    res = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    stdout_text = res.stdout.decode("utf-8", errors="replace")
    stderr_text = res.stderr.decode("utf-8", errors="replace")

    if stdout_text.strip():
        print("[ECJ OUT]\n", stdout_text)
    if stderr_text.strip():
        print("[ECJ ERR]\n", stderr_text)

    if res.returncode != 0:
        print(f"Compilation failed with exit code {res.returncode}")
        sys.exit(res.returncode)

    print("Compilation succeeded! Creating plugin jar...")

    # 4. Package jar
    with zipfile.ZipFile(out_jar, "w", zipfile.ZIP_DEFLATED) as z:
        # Add plugin.yml, config.yml, and embedded SoulStone-ResourcePack.zip
        for r_name in ["plugin.yml", "config.yml", "SoulStone-ResourcePack.zip"]:
            r_path = os.path.join(res_dir, r_name)
            if os.path.exists(r_path):
                z.write(r_path, r_name)
                print(f"  Added resource: {r_name}")

        # Add compiled class files
        class_count = 0
        for dirpath, _, filenames in os.walk(bin_dir):
            for f in filenames:
                full_path = os.path.join(dirpath, f)
                rel_path = os.path.relpath(full_path, bin_dir)
                z.write(full_path, rel_path)
                class_count += 1
        print(f"  Added {class_count} class files.")

    print(f"Build complete! Output jar: {out_jar} ({os.path.getsize(out_jar):,} bytes)")

if __name__ == "__main__":
    main()
