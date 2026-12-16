# Where the database backups go: a private bucket in Object Storage, outside the
# machine, so losing the machine does not lose the data.
#
# The cluster gets a write-only URL (a pre-authenticated request): it can add new
# backups but not read, list, overwrite or delete them. Together with the retention
# rule (no backup can be changed or deleted before it is backup_retention_days old),
# someone who takes over the cluster still cannot destroy the backups.

data "oci_objectstorage_namespace" "this" {
  compartment_id = var.tenancy_ocid
}

resource "oci_objectstorage_bucket" "backups" {
  compartment_id = local.compartment_id
  namespace      = data.oci_objectstorage_namespace.this.namespace
  name           = "${var.name}-backups"
  access_type    = "NoPublicAccess"
  storage_tier   = "Standard"
  # Retention rules need versioning off; overwriting is prevented by the rule itself.
  versioning = "Disabled"

  retention_rules {
    display_name = "keep-${var.backup_retention_days}-days"
    duration {
      time_amount = var.backup_retention_days
      time_unit   = "DAYS"
    }
  }
}

# Object Storage itself deletes each backup one day after its retention ends. For
# that it needs permission to delete objects on your behalf.
resource "oci_identity_policy" "object_lifecycle" {
  compartment_id = var.tenancy_ocid
  name           = "${var.name}-object-lifecycle"
  description    = "Lets Object Storage delete expired backups of ${var.name}"
  statements = [
    "Allow service objectstorage-${var.region} to manage object-family in ${local.policy_location}",
  ]
}

resource "oci_objectstorage_object_lifecycle_policy" "backups" {
  namespace = data.oci_objectstorage_namespace.this.namespace
  bucket    = oci_objectstorage_bucket.backups.name

  rules {
    name        = "delete-expired-backups"
    action      = "DELETE"
    is_enabled  = true
    target      = "objects"
    time_amount = var.backup_retention_days + 1
    time_unit   = "DAYS"
  }

  depends_on = [oci_identity_policy.object_lifecycle]
}

# The write-only URL expires after a year. To renew it:
#   terraform apply -replace=time_offset.backup_upload_url_expiry
# and put the new URL in the cluster's secrets.
resource "time_offset" "backup_upload_url_expiry" {
  offset_years = 1
}

resource "oci_objectstorage_preauthrequest" "backup_upload" {
  namespace             = data.oci_objectstorage_namespace.this.namespace
  bucket                = oci_objectstorage_bucket.backups.name
  name                  = "${var.name}-backup-upload"
  access_type           = "AnyObjectWrite"
  bucket_listing_action = "Deny"
  time_expires          = time_offset.backup_upload_url_expiry.rfc3339
}
