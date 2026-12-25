// Run with mongosh against the application database while attempt writers are stopped.
(() => {
    const attempts = db.getCollection("attempts");
    const oldName = "one_active_attempt_per_player_and_quiz";
    const newName = "one_active_attempt_per_player_and_game";
    const key = { activeKey: 1 };
    const options = { unique: true, partialFilterExpression: { activeKey: { $exists: true } } };
    const expectedFields = new Set(["v", "key", "name", "unique", "partialFilterExpression"]);
    const indexes = db.getCollectionInfos({ name: "attempts" }).length ? attempts.getIndexes() : [];
    const legacy = indexes.find(index => index.name === oldName);
    const current = indexes.find(index => index.name === newName);

    function verifyDefinition(index) {
        if (JSON.stringify(index.key) !== JSON.stringify(key)
                || index.unique !== true
                || JSON.stringify(index.partialFilterExpression) !== JSON.stringify(options.partialFilterExpression)
                || Object.keys(index).some(field => !expectedFields.has(field))) {
            throw Error(`Unexpected definition for index ${index.name}. Review it before migrating.`);
        }
    }

    if (current) {
        verifyDefinition(current);
        if (legacy) {
            throw Error("Both active-attempt index names exist. Review them before migrating.");
        }
        print(`Index ${newName} already exists.`);
        return;
    }
    if (!legacy) {
        const other = indexes.find(index => JSON.stringify(index.key) === JSON.stringify(key));
        if (other) {
            throw Error(`Found index ${other.name} on activeKey. Review it before migrating.`);
        }
        print("No legacy active-attempt index found. The application will create the index on startup.");
        return;
    }

    verifyDefinition(legacy);
    attempts.dropIndex(oldName);
    try {
        attempts.createIndex(key, { ...options, name: newName });
    } catch (failure) {
        // A failed response can arrive after the server committed the index build.
        const installed = attempts.getIndexes().find(index => index.name === newName);
        if (installed) {
            verifyDefinition(installed);
        } else {
            attempts.createIndex(key, { ...options, name: oldName });
            throw failure;
        }
    }
    print(`Migrated ${oldName} to ${newName}.`);
})();
