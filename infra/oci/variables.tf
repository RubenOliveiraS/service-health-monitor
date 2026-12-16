variable "tenancy_ocid" {
  description = "OCID of your tenancy (Profile → Tenancy in the console)."
  type        = string

  validation {
    condition     = startswith(var.tenancy_ocid, "ocid1.tenancy.")
    error_message = "It must be a tenancy OCID (ocid1.tenancy...)."
  }
}

variable "compartment_ocid" {
  description = "Compartment for everything this creates. Leave it empty to use the tenancy's root compartment."
  type        = string
  default     = null

  validation {
    condition     = var.compartment_ocid == null || startswith(coalesce(var.compartment_ocid, "x"), "ocid1.compartment.")
    error_message = "It must be a compartment OCID (ocid1.compartment...) or empty."
  }
}

variable "region" {
  description = "Region identifier, for example eu-madrid-1. Always Free resources exist only in your home region."
  type        = string
}

variable "oci_profile" {
  description = "Profile of ~/.oci/config with the API key to use."
  type        = string
  default     = "DEFAULT"
}

variable "name" {
  description = "Prefix for the names of everything created."
  type        = string
  default     = "health-monitor"

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{1,30}$", var.name))
    error_message = "Lowercase letters, digits and hyphens, starting with a letter."
  }
}

variable "ssh_public_key" {
  description = "Your SSH public key (the contents of the .pub file)."
  type        = string

  validation {
    condition     = can(regex("^(ssh-ed25519|ssh-rsa|ecdsa-sha2-nistp[0-9]+) ", var.ssh_public_key))
    error_message = "It must be an OpenSSH public key, such as the contents of ~/.ssh/id_ed25519.pub."
  }
}

variable "admin_cidr" {
  description = "The only address range allowed to connect by SSH, usually your public IP with /32."
  type        = string

  validation {
    condition     = can(cidrnetmask(var.admin_cidr)) && !endswith(var.admin_cidr, "/0")
    error_message = "It must be an IPv4 range such as 203.0.113.7/32, and not the whole internet."
  }
}

variable "ocpus" {
  description = "Ampere A1 cores. Always Free covers 4 in total per tenancy."
  type        = number
  default     = 2

  validation {
    condition     = var.ocpus >= 1 && var.ocpus <= 4
    error_message = "Between 1 and 4, to stay within Always Free."
  }
}

variable "memory_gbs" {
  description = "Memory in GB. Always Free covers 24 GB in total per tenancy."
  type        = number
  default     = 12

  validation {
    condition     = var.memory_gbs >= 6 && var.memory_gbs <= 24
    error_message = "Between 6 and 24 GB."
  }
}

variable "boot_volume_gbs" {
  description = "Size of the boot disk, which also holds the database. Always Free covers 200 GB of block storage in total."
  type        = number
  default     = 50

  validation {
    condition     = var.boot_volume_gbs >= 47 && var.boot_volume_gbs <= 200
    error_message = "Between 47 (Oracle's minimum) and 200 GB."
  }
}

variable "availability_domain_number" {
  description = "Which availability domain of the region to use (1, 2 or 3). Try another if Oracle reports no capacity."
  type        = number
  default     = 1
}

variable "k3s_version" {
  description = "k3s release installed on first boot."
  type        = string
  default     = "v1.37.4+k3s1"

  validation {
    condition     = can(regex("^v[0-9]+\\.[0-9]+\\.[0-9]+\\+k3s[0-9]+$", var.k3s_version))
    error_message = "A k3s release such as v1.37.4+k3s1."
  }
}

variable "backup_retention_days" {
  description = "Days each backup is kept. During this time nobody can overwrite or delete it."
  type        = number
  default     = 30

  validation {
    condition     = var.backup_retention_days >= 7
    error_message = "At least 7 days."
  }
}
