-- Guards the entity writes in a sync batch with the matching device sequence CAS.
ALTER TABLE devices ADD COLUMN sync_nonce TEXT;
